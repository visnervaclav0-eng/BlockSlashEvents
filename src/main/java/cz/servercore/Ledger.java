package cz.servercore;

import java.io.*;
import java.math.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** A single atomic snapshot contains balances, payment preferences and audit history. */
final class Ledger {
    static final long MAX = 100_000_000_000L; // 1 billion currency units
    private final Path file;
    private final long initial;
    private final SqlLedger sql;
    private Properties state = new Properties();
    Ledger(Path file, long initial) throws IOException {
        this(file,initial,null);
    }
    Ledger(Path file,long initial,SqlLedger sql)throws IOException{
        this.file=file; this.initial=initial; this.sql=sql;
        if(initial<0||initial>MAX)throw new IllegalArgumentException("eco.amount");
        Properties database=sql==null?null:sql.load();
        if(database!=null)state=database;else if(Files.exists(file))try(var in=Files.newInputStream(file)){state.load(in);}
        // Fail closed on damaged balance records instead of resetting money.
        for(String k:state.stringPropertyNames()) if(k.startsWith("balance.")||k.startsWith("bank.")) {
            UUID.fromString(k.substring(k.indexOf('.')+1)); long n=Long.parseLong(state.getProperty(k));
            if(n<0||n>MAX)throw new IOException("Invalid balance: "+k);
        }
        if(sql!=null&&database==null)sql.save(state);
    }
    static long parse(String text){
        if(text==null||!text.matches("[0-9]{1,10}([.,][0-9]{1,2})?"))throw new IllegalArgumentException("eco.amount");
        try{long n=new BigDecimal(text.replace(',','.')).movePointRight(2).longValueExact();if(n>MAX)throw new ArithmeticException();return n;}
        catch(ArithmeticException ex){throw new IllegalArgumentException("eco.amount");}
    }
    static long fromDouble(double amount){
        if(!Double.isFinite(amount)||amount<0)throw new IllegalArgumentException("eco.amount");
        try{long n=BigDecimal.valueOf(amount).movePointRight(2).setScale(0,RoundingMode.HALF_UP).longValueExact();if(n>MAX)throw new ArithmeticException();return n;}catch(ArithmeticException e){throw new IllegalArgumentException("eco.amount");}
    }
    static String decimal(long cents){return BigDecimal.valueOf(cents,2).toPlainString();}
    private String key(UUID id){return "balance."+id;}
    synchronized boolean has(UUID id){return state.containsKey(key(id));}
    synchronized long balance(UUID id){return Long.parseLong(state.getProperty(key(id),"0"));}
    synchronized String name(UUID id){return state.getProperty("name."+id,id.toString());}
    synchronized UUID find(String name){UUID match=null;for(UUID id:accounts())if(name(id).equalsIgnoreCase(name)){if(match!=null)return null;match=id;}return match;}
    synchronized List<UUID> accounts(){return state.stringPropertyNames().stream().filter(k->k.startsWith("balance.")).map(k->UUID.fromString(k.substring(8))).sorted().toList();}
    synchronized boolean accepts(UUID id){return Boolean.parseBoolean(state.getProperty("accept."+id,"true"));}
    private Properties copy(){Properties p=new Properties();p.putAll(state);return p;}
    private void commit(Properties p) throws IOException {
        if(sql!=null){sql.save(p);state=p;return;}
        Files.createDirectories(file.toAbsolutePath().getParent());Path tmp=Files.createTempFile(file.toAbsolutePath().getParent(),"economy-",".tmp");
        try{try(var out=new FileOutputStream(tmp.toFile())){p.store(out,"ServerCore economy");out.getFD().sync();}Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);state=p;}finally{try{Files.deleteIfExists(tmp);}catch(IOException ignored){}}
    }
    private void audit(Properties p,String actor,String action,UUID a,UUID b,long n,long fee){
        long seq=Long.parseLong(p.getProperty("sequence","0"))+1;p.setProperty("sequence",Long.toString(seq));
        p.setProperty("audit."+seq,Instant.now()+" | "+actor+" | "+action+" | "+a+" | "+(b==null?"-":b)+" | "+decimal(n)+" | fee="+decimal(fee));
        p.remove("audit."+(seq-1000));
    }
    synchronized List<String> history(UUID id,int limit){long seq=Long.parseLong(state.getProperty("sequence","0"));List<String> out=new ArrayList<>();for(long i=seq;i>Math.max(0,seq-1000)&&out.size()<limit;i--){String row=state.getProperty("audit."+i,"");if(id==null||row.contains(" | "+id+" | "))out.add(row);}return out;}
    synchronized void register(UUID id,String name) throws IOException {
        if(has(id)&&Objects.equals(state.getProperty("name."+id),name))return;
        Properties p=copy();if(!has(id)){p.setProperty(key(id),Long.toString(initial));audit(p,"SYSTEM","OPEN",id,null,initial,0);}
        if(name!=null&&!name.isBlank())p.setProperty("name."+id,name);commit(p);
    }
    synchronized void toggle(UUID id) throws IOException {check(id);Properties p=copy();p.setProperty("accept."+id,Boolean.toString(!accepts(id)));commit(p);}
    private void check(UUID id){if(id==null||!has(id))throw new IllegalArgumentException("eco.account");}
    private void set(Properties p,UUID id,long n){if(n<0)throw new IllegalArgumentException("eco.funds");if(n>MAX)throw new IllegalArgumentException("eco.cap");p.setProperty(key(id),Long.toString(n));}
    synchronized void transfer(UUID from,UUID to,long n,long fee,String actor) throws IOException {
        check(from);check(to);if(from.equals(to))throw new IllegalArgumentException("eco.self");if(n<=0||fee<0||n>MAX||fee>MAX)throw new IllegalArgumentException("eco.amount");if(!accepts(to))throw new IllegalArgumentException("eco.blocked");
        Properties p=copy();set(p,from,balance(from)-n-fee);set(p,to,balance(to)+n);audit(p,actor,"PAY",from,to,n,fee);commit(p);
    }
    synchronized long change(UUID id,String operation,long amount,String actor) throws IOException {
        check(id);if(amount<0||amount>MAX)throw new IllegalArgumentException("eco.amount");long before=balance(id);long after=switch(operation){case "give","sell","deposit"->before+amount;case "take","withdraw"->before-amount;case "set"->amount;case "reset"->initial;default->throw new IllegalArgumentException("eco.operation");};
        Properties p=copy();set(p,id,after);audit(p,actor,operation.toUpperCase(Locale.ROOT),id,null,operation.equals("reset")?initial:amount,0);commit(p);return after;
    }

    synchronized byte[] exportSnapshot()throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();state.store(out,"ServerCore economy backup");return out.toByteArray();}
    synchronized long bank(UUID id){check(id);return Long.parseLong(state.getProperty("bank."+id,"0"));}
    synchronized void bankMove(UUID id,long amount,boolean deposit,String actor)throws IOException{
        check(id);if(amount<=0||amount>MAX)throw new IllegalArgumentException("eco.amount");
        long old=bank(id),next=deposit?old+amount:old-amount;
        if(next<0)throw new IllegalArgumentException("eco.funds");if(next>MAX)throw new IllegalArgumentException("eco.cap");
        Properties p=copy();set(p,id,deposit?balance(id)-amount:balance(id)+amount);
        p.setProperty("bank."+id,Long.toString(next));audit(p,actor,deposit?"BANK_DEPOSIT":"BANK_WITHDRAW",id,null,amount,0);commit(p);
    }
    synchronized void daily(UUID id,long epochDay,long amount,String actor)throws IOException{
        check(id);if(amount<=0||amount>MAX)throw new IllegalArgumentException("eco.amount");
        long last=Long.parseLong(state.getProperty("daily."+id,"-1"));if(epochDay<=last)throw new IllegalArgumentException("extra.daily.wait");
        Properties p=copy();set(p,id,balance(id)+amount);p.setProperty("daily."+id,Long.toString(epochDay));audit(p,actor,"DAILY",id,null,amount,0);commit(p);
    }
}
