package cz.servercore;
import java.util.*;
public final class PriorityRulesTest{
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    static void rejects(Runnable r){try{r.run();}catch(IllegalArgumentException expected){return;}throw new AssertionError("Expected invalid route");}
    public static void main(String[] args){
        Map<String,String> m=PriorityRules.mappings("LiteBans",new String[]{"banip","kick,ban","ipban=banip"});
        check(m.size()==4&&m.get("kick").equals("litebans:kick")&&m.get("ipban").equals("litebans:banip"));
        check(PriorityRules.route("/BANIP Alex reason with spaces",m).rewritten().equals("/litebans:banip Alex reason with spaces"));
        check(PriorityRules.route("kick Alex  exact  reason",m).rewritten().equals("litebans:kick Alex  exact  reason"));
        check(PriorityRules.route("/minecraft:ban-ip Alex",m)==null);
        check(PriorityRules.route("/litebans:kick Alex",m)==null);
        check(PriorityRules.route("/say kick Alex",m)==null);
        check(PriorityRules.route("/priority litebans kick",Map.of("priority","bad:x"))==null);
        check(PriorityRules.route("/kick",PriorityRules.mappings("minecraft",new String[]{"kick"})).rewritten().equals("/minecraft:kick"));
        check(PriorityRules.mappings("minecraft",new String[]{"banip=ban-ip"}).get("banip").equals("minecraft:ban-ip"));
        check(PriorityRules.resetSources(new String[]{"kick,ban","banip"}).size()==3);
        rejects(()->PriorityRules.mappings("litebans",new String[]{"kick:foo"}));
        rejects(()->PriorityRules.mappings("litebans",new String[]{"priority"}));
        rejects(()->PriorityRules.mappings("litebans",new String[]{"kick=a","kick=b"}));
        rejects(()->PriorityRules.mappings("litebans",new String[]{"kick,"}));
        rejects(()->PriorityRules.mappings("litebans",new String[]{"kick=ban Alex"}));
        rejects(()->PriorityRules.target("litebans:ban:foo"));
        System.out.println("PriorityRulesTest: OK");
    }
}
