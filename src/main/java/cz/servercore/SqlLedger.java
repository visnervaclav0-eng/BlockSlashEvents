package cz.servercore;
import java.io.*;
import java.sql.*;
import java.util.Properties;

/** Optional one-row transactional snapshot backend, single active ServerCore instance. */
final class SqlLedger {
    private final String url,user,password;
    private long revision=-1;
    SqlLedger(String url,String user,String password,boolean mysql)throws IOException{
        this.url=url;this.user=user;this.password=password;
        try{
            Class.forName(mysql?"com.mysql.cj.jdbc.Driver":"org.sqlite.JDBC");
            try(Connection c=connection();Statement s=c.createStatement()){
                s.executeUpdate("CREATE TABLE IF NOT EXISTS servercore_ledger (id INTEGER PRIMARY KEY, rev BIGINT NOT NULL, payload "+(mysql?"LONGBLOB":"BLOB")+" NOT NULL)");
            }
        }catch(ClassNotFoundException|SQLException ex){throw new IOException("Cannot initialize economy SQL storage; check driver and configuration (no fallback to file).",ex);}
    }
    private Connection connection()throws SQLException{return user==null?DriverManager.getConnection(url):DriverManager.getConnection(url,user,password);}
    Properties load()throws IOException {
        try(Connection c=connection();PreparedStatement q=c.prepareStatement("SELECT rev, payload FROM servercore_ledger WHERE id=1");ResultSet r=q.executeQuery()){
            if(!r.next())return null;Properties p=new Properties();p.load(new ByteArrayInputStream(r.getBytes(2)));revision=r.getLong(1);return p;
        }catch(SQLException ex){throw new IOException("Cannot read economy SQL storage",ex);}
    }
    void save(Properties p)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();p.store(bytes,"ServerCore economy SQL snapshot");
        String sql=revision<0?"INSERT INTO servercore_ledger (id,rev,payload) VALUES (1,?,?)":"UPDATE servercore_ledger SET rev=?,payload=? WHERE id=1 AND rev=?";
        try(Connection c=connection()){
            c.setAutoCommit(false);
            try(PreparedStatement q=c.prepareStatement(sql)){
                q.setLong(1,revision+1);q.setBytes(2,bytes.toByteArray());if(revision>=0)q.setLong(3,revision);
                if(q.executeUpdate()!=1)throw new SQLException("Concurrent ledger writer; stop and restart this server after resolving the conflict.");
                c.commit();revision++;
            }catch(SQLException ex){try{c.rollback();}catch(SQLException ignored){}throw ex;}
        }catch(SQLException ex){throw new IOException("Economy SQL transaction failed; no write to file fallback",ex);}
    }
}
