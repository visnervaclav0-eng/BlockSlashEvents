package cz.servercore;
import java.nio.file.*;
import java.util.UUID;

public final class ExtraLedgerTest {
    private static void equal(long actual,long expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
    private static void rejected(Runnable action){try{action.run();throw new AssertionError("Expected failure");}catch(IllegalArgumentException expected){}}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("sc-extras");
        Path file=dir.resolve("ledger.properties");UUID player=UUID.randomUUID();
        Ledger a=new Ledger(file,10000);a.register(player,"Test");
        a.bankMove(player,4000,true,"Test");equal(a.balance(player),6000);equal(a.bank(player),4000);
        a.bankMove(player,1000,false,"Test");equal(a.balance(player),7000);equal(a.bank(player),3000);
        a.daily(player,20000,2500,"Test");equal(a.balance(player),9500);
        rejected(()->{try{a.daily(player,20000,2500,"Test");}catch(java.io.IOException e){throw new AssertionError(e);}});
        rejected(()->{try{a.bankMove(player,4000,false,"Test");}catch(java.io.IOException e){throw new AssertionError(e);}});
        equal(a.balance(player),9500);equal(a.bank(player),3000);
        Ledger b=new Ledger(file,10000);equal(b.balance(player),9500);equal(b.bank(player),3000);
        b.daily(player,20001,2500,"Test");equal(b.balance(player),12000);
        Files.write(dir.resolve("export.properties"),b.exportSnapshot());Ledger c=new Ledger(dir.resolve("export.properties"),10000);equal(c.balance(player),12000);equal(c.bank(player),3000);
        if(args.length>0&&args[0].equals("sqlite")){
            String url="jdbc:sqlite:"+dir.resolve("economy.db");
            Ledger sql=new Ledger(file,10000,new SqlLedger(url,null,null,false));equal(sql.balance(player),12000);equal(sql.bank(player),3000);
            sql.bankMove(player,2000,true,"test");Ledger restarted=new Ledger(file,10000,new SqlLedger(url,null,null,false));equal(restarted.bank(player),5000);equal(restarted.balance(player),10000);
            Ledger competing=new Ledger(file,10000,new SqlLedger(url,null,null,false));restarted.bankMove(player,1000,false,"test");try{competing.daily(player,20002,2500,"test");throw new AssertionError("Expected competing writer to fail");}catch(java.io.IOException expected){}
            Ledger after=new Ledger(file,10000,new SqlLedger(url,null,null,false));equal(after.bank(player),4000);equal(after.balance(player),11000);
            System.out.println("SQLite migration, restart and CAS: OK");
        }
        System.out.println("ExtraLedgerTest: OK");
    }
}
