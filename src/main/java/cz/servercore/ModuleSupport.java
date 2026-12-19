package cz.servercore;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.io.IOException;
import java.util.*;

abstract class ModuleSupport {
    final ServerCore plugin;
    final Store store;
    ModuleSupport(ServerCore plugin,String file)throws Exception{this.plugin=plugin;store=new Store(plugin.getDataFolder().toPath().resolve(file));}
    void need(boolean ok,String key){if(!ok)throw new IllegalArgumentException(key);}
    void permission(CommandSender s,String node){need(s.hasPermission(node),"eco.permission");}
    Player player(CommandSender s){need(s instanceof Player,"Tento příkaz vyžaduje hráče.");return (Player)s;}
    OfflinePlayer known(CommandSender s,String name){
        Player online=Bukkit.getPlayerExact(name);
        if(online!=null){need(!(s instanceof Player viewer)||viewer.canSee(online),"eco.account");return online;}
        OfflinePlayer match=null;
        for(OfflinePlayer p:Bukkit.getOfflinePlayers())if(name.equalsIgnoreCase(p.getName())){need(match==null,"eco.account");match=p;}
        need(match!=null,"eco.account");return match;
    }
    void say(CommandSender s,String key,Object... values){String msg=plugin.tr(key);for(int i=0;i<values.length;i++)msg=msg.replace("{"+i+"}",String.valueOf(values[i]));plugin.tell(s,msg);}
    String join(String[] a,int i){return String.join(" ",Arrays.copyOfRange(a,i,a.length));}
    String shortText(String[] a,int i,int max){String text=join(a,i);need(!text.isBlank()&&text.length()<=max&&!text.contains("\n")&&!text.contains("\r"),"extra.text");return text;}
    String color(String s){return ChatColor.translateAlternateColorCodes('&',s);}
    int integer(String s,int min,int max){int n=Integer.parseInt(s);need(n>=min&&n<=max,"extra.range");return n;}
    long duration(String s,long min,long max){long n=Rules.seconds(s);need(n>=min&&n<=max,"extra.range");return n;}
    String id(String raw){return Rules.name(raw);}
    List<String> filter(Collection<String> options,String prefix){return options.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))).distinct().sorted().limit(100).toList();}
    List<String> names(CommandSender s){return Bukkit.getOnlinePlayers().stream().filter(p->!(s instanceof Player v)||v.canSee(p)).map(Player::getName).toList();}
    void change(Runnable action)throws IOException{
        String snapshot=store.data.saveToString();
        try{action.run();store.save();}
        catch(IOException|RuntimeException ex){try{store.data.loadFromString(snapshot);}catch(Exception failed){plugin.getLogger().severe("State recovery failed: "+failed);}throw ex;}
    }
    void audit(CommandSender s,String action){plugin.getLogger().info(s.getName()+" "+action);}
}
