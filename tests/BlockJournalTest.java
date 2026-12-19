package cz.servercore;
import java.nio.file.*;
import java.util.*;
public final class BlockJournalTest{
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("blockjournal"),file=dir.resolve("blocks.tsv");
        UUID world=UUID.randomUUID(),alice=UUID.randomUUID(),bob=UUID.randomUUID();
        var p=new BlockJournal.Position(world,0,64,0);var q=new BlockJournal.Position(world,4,64,0);
        BlockJournal j=new BlockJournal(file,50);
        var first=j.append(1000,alice,"Alice",p,"PLACE","minecraft:air","minecraft:stone",true);
        j.append(2000,bob,"Bob",p,"BREAK","minecraft:stone","minecraft:air",true);
        var third=j.append(3000,alice,"Alice",q,"PLACE","minecraft:air","minecraft:stone",true);
        check(!j.latest(first)&&j.latest(third));check(j.query(p,5,0,"Alice",true,10).equals(List.of(third)));
        check(j.query(p,3,0,"Alice",true,10).isEmpty());check(j.query(p,5,2500,"*",false,10).size()==1);
        j.append(4000,bob,"Bob",q,"ROLLBACK","minecraft:stone","minecraft:air",false);
        check(j.query(p,5,0,"Alice",true,10).isEmpty());
        var restored=new BlockJournal(file,50);check(restored.size()==4&&restored.at(p).size()==2&&restored.query(p,5,0,"Alice",true,10).isEmpty());
        var limited=new BlockJournal(file,2);check(limited.size()==2&&limited.at(p).isEmpty());
        check(EnchantRules.extraSharpness(1000,255)==372.5);
        check(EnchantRules.extraSharpness(1000,0)==0&&EnchantRules.extraSharpness(255,255)==0&&EnchantRules.extraSharpness(100001,255)==0);
        Files.delete(file);Files.delete(dir);System.out.println("BlockJournalTest and EnchantRules: OK");
    }
}
