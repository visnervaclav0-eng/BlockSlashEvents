package cz.servercore;
import java.nio.file.*;
import java.util.*;
public final class LedgerTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    interface Call{void run()throws Exception;}
    static void rejects(Call c)throws Exception{try{c.run();}catch(IllegalArgumentException ex){return;}throw new AssertionError("Expected rejection");}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("servercore-ledger");Path file=dir.resolve("economy.properties");
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();Ledger l=new Ledger(file,10000);
        l.register(a,"Alice");l.register(b,"Bob");check(l.balance(a)==10000&&l.balance(b)==10000);
        l.register(a,"Alice");check(l.balance(a)==10000);
        check(Ledger.parse("12,34")==1234&&Ledger.parse("12.34")==1234&&Ledger.decimal(1234).equals("12.34"));
        for(String bad:List.of("-1","NaN","1e3","1.001","1000000000.01","Infinity",""))rejects(()->Ledger.parse(bad));
        rejects(()->Ledger.fromDouble(Double.NaN));rejects(()->Ledger.fromDouble(-0.1));
        l.transfer(a,b,5000,100,"Alice");check(l.balance(a)==4900&&l.balance(b)==15000);
        rejects(()->l.transfer(a,b,5000,0,"Alice"));rejects(()->l.transfer(a,a,100,0,"Alice"));rejects(()->l.transfer(a,b,-1,0,"Alice"));
        check(l.balance(a)==4900&&l.balance(b)==15000);l.toggle(b);rejects(()->l.transfer(a,b,1,0,"Alice"));
        l.change(b,"set",Ledger.MAX,"console");l.toggle(b);rejects(()->l.transfer(a,b,1,0,"Alice"));check(l.balance(a)==4900);
        l.change(b,"reset",0,"console");l.change(a,"give",100,"console");l.change(a,"take",100,"console");
        Ledger loaded=new Ledger(file,10000);check(loaded.balance(a)==4900&&loaded.balance(b)==10000&&loaded.accepts(b)&&loaded.find("ALICE").equals(a));
        check(loaded.history(b,10).stream().anyMatch(x->x.contains("PAY")));check(loaded.history(a,10).stream().anyMatch(x->x.contains("TAKE")));
        // Force failed snapshot replacement; existing in-memory balance must remain unchanged.
        Files.delete(file);Files.createDirectory(file);try{l.change(a,"give",100,"console");throw new AssertionError("Expected I/O failure");}catch(java.io.IOException expected){}check(l.balance(a)==4900);
        Files.delete(file);Files.delete(dir);System.out.println("LedgerTest: OK");
    }
}
