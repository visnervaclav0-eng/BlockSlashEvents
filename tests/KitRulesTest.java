package cz.servercore;
import java.util.*;
public final class KitRulesTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static final class Stack {
        final String type;final int max;int amount;
        Stack(String t,int n,int max){type=t;amount=n;this.max=max;}
    }
    static final KitRules.StackOps<Stack> OPS=new KitRules.StackOps<>(){
        public boolean empty(Stack s){return s==null||s.amount<=0;}
        public boolean valid(Stack s){return !empty(s)&&s.amount<=s.max;}
        public Stack copy(Stack s){return new Stack(s.type,s.amount,s.max);}
        public boolean similar(Stack a,Stack b){return a.type.equals(b.type);}
        public int amount(Stack s){return s.amount;}
        public int maximum(Stack s){return s.max;}
        public void amount(Stack s,int n){s.amount=n;}
    };
    public static void main(String[] args){
        check(KitRules.Rank.find("Delta+")==KitRules.Rank.DELTAPLUS);
        check(KitRules.Rank.find("DELTAplus")==KitRules.Rank.DELTAPLUS);
        check(KitRules.Rank.find("VIP").banner.equals("YELLOW_BANNER"));
        check(Arrays.stream(KitRules.Rank.values()).map(r->r.slot).distinct().count()==5);
        check(KitRules.remaining(1000,1500,60)==60);
        check(KitRules.remaining(1000,61000,60)==0);
        check(KitRules.remaining(1000,500,60)==60);
        check(KitRules.remaining(1000,1500,0)==0);
        Stack existing=new Stack("bread",60,64), reward=new Stack("bread",9,64);
        List<Stack> before=Arrays.asList(existing,null);
        var result=KitRules.fit(before,List.of(reward),64,OPS);
        check(result.get(0).amount==64&&result.get(1).amount==5);
        check(existing.amount==60&&reward.amount==9&&before.get(1)==null);
        check(KitRules.fit(List.of(existing),List.of(reward),64,OPS)==null);
        check(existing.amount==60&&reward.amount==9);
        check(KitRules.fit(Arrays.asList(existing,null),List.of(new Stack("tool",1,1),reward),64,OPS)==null);
        check(KitRules.fit(Arrays.asList(null,null),List.of(new Stack("bread",64,64)),32,OPS).get(1).amount==32);
        try{KitRules.fit(before,List.of(new Stack("tool",2,1)),64,OPS);throw new AssertionError("Invalid reward accepted");}catch(IllegalArgumentException expected){}
        System.out.println("KitRulesTest: OK");
    }
}
