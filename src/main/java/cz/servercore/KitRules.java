package cz.servercore;
import java.util.*;

final class KitRules {
    enum Rank {
        DEFAULT("default","Default","GRAY_BANNER","&7",11),
        VIP("vip","VIP","YELLOW_BANNER","&e",12),
        MVP("mvp","MVP","ORANGE_BANNER","&6",13),
        DELTA("delta","Delta","BLUE_BANNER","&9",14),
        DELTAPLUS("deltaplus","Delta+","LIGHT_BLUE_BANNER","&b",15);
        final String id, label, banner, color; final int slot;
        Rank(String id,String label,String banner,String color,int slot){this.id=id;this.label=label;this.banner=banner;this.color=color;this.slot=slot;}
        String permission(){return "servercore.kit."+id;}
        static Rank find(String raw){
            String key=raw.toLowerCase(Locale.ROOT);
            if(key.equals("delta+"))key="deltaplus";
            for(Rank rank:values())if(rank.id.equals(key))return rank;
            throw new IllegalArgumentException("kits.unknown");
        }
    }
    static long remaining(long last,long now,long cooldownSeconds){
        if(last<=0||cooldownSeconds<=0)return 0;
        long duration=Math.min(31536000L,cooldownSeconds)*1000;
        // Bound time remaining if the system clock moves backwards.
        long elapsed=now>=last?now-last:0;
        return elapsed>=duration?0:(duration-elapsed+999)/1000;
    }
    interface StackOps<T> {
        boolean empty(T stack);
        boolean valid(T stack);
        T copy(T stack);
        boolean similar(T a,T b);
        int amount(T stack);
        int maximum(T stack);
        void amount(T stack,int quantity);
    }
    static <T> List<T> fit(List<T> current,List<T> rewards,int inventoryLimit,StackOps<T> ops){
        if(inventoryLimit<=0)throw new IllegalArgumentException("kits.invalid");
        List<T> next=new ArrayList<>(current.size());
        for(T stack:current)next.add(ops.empty(stack)?null:ops.copy(stack));
        for(T item:rewards){
            if(!ops.valid(item))throw new IllegalArgumentException("kits.invalid");
            int remaining=ops.amount(item);
            for(T slot:next){
                if(remaining==0)break;
                if(!ops.empty(slot)&&ops.similar(slot,item)){
                    int moved=Math.min(remaining,Math.max(0,Math.min(inventoryLimit,ops.maximum(slot))-ops.amount(slot)));
                    ops.amount(slot,ops.amount(slot)+moved);remaining-=moved;
                }
            }
            for(int i=0;i<next.size()&&remaining>0;i++)if(ops.empty(next.get(i))){
                int moved=Math.min(remaining,Math.min(inventoryLimit,ops.maximum(item)));
                if(moved<=0)return null;
                T copy=ops.copy(item);ops.amount(copy,moved);next.set(i,copy);remaining-=moved;
            }
            if(remaining>0)return null;
        }
        return next;
    }
    private KitRules(){}
}
