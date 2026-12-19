package cz.servercore;
import java.util.*;
public final class CommandVisibilityTest {
    public static void main(String[] args){
        List<String> all=List.of("kick","fly","showdomain","minecraft:give","servercore:kick","litebans:kick","bukkit:help","essentials:home","some-custom:command","help","kits");
        Set<String> tree=new LinkedHashSet<>(all);
        CommandVisibility.filter(tree,false);
        if(!tree.equals(new LinkedHashSet<>(List.of("kick","fly","showdomain","help","kits"))))throw new AssertionError(tree);
        tree=new LinkedHashSet<>(all);CommandVisibility.filter(tree,true);
        if(!tree.equals(new LinkedHashSet<>(all)))throw new AssertionError(tree);
        if(!CommandVisibility.parse("TRUE")||CommandVisibility.parse("False"))throw new AssertionError();
        try{CommandVisibility.parse("on");throw new AssertionError();}catch(IllegalArgumentException expected){}
        System.out.println("CommandVisibilityTest: OK");
    }
}
