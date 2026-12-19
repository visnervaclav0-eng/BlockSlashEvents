package cz.servercore;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class ModerationModule extends ModuleSupport implements Listener {
    static final Set<String> COMMANDS=Set.of("ban","tempban","unban","mute","tempmute","unmute","warn","warnings","setjail","jail","unjail","modhistory");
    private record Penalty(long until,String reason){boolean active(){return until==0||until>System.currentTimeMillis();}}
    private final Map<UUID,Penalty> bans=new ConcurrentHashMap<>(),mutes=new ConcurrentHashMap<>();
    ModerationModule(ServerCore p)throws Exception{super(p,"moderation.yml");load("ban",bans);load("mute",mutes);}
    private void load(String type,Map<UUID,Penalty> map){
        for(String raw:store.keys("players")){UUID id=UUID.fromString(raw);String k="players."+raw+"."+type;if(store.data.contains(k+".until"))map.put(id,new Penalty(store.data.getLong(k+".until"),store.data.getString(k+".why","")));}
    }
    private boolean active(Map<UUID,Penalty> map,UUID id){Penalty p=map.get(id);return p!=null&&p.active();}
    boolean muted(Player p){return active(mutes,p.getUniqueId());}
    private String base(UUID u){return "players."+u;}
    boolean jailed(UUID u){return store.data.getBoolean(base(u)+".jail");}
    private String reason(String[] a,int from){return a.length>from?shortText(a,from,300):plugin.tr("mod.default");}
    private void history(UUID player,String actor,String text){
        String k=base(player)+".history";List<String> entries=new ArrayList<>(store.data.getStringList(k));entries.add(java.time.Instant.now()+" | "+actor+" | "+text);while(entries.size()>100)entries.remove(0);store.data.set(k,entries);
    }
    private void protect(CommandSender actor,OfflinePlayer target){
        need(!(actor instanceof Player p)||!p.getUniqueId().equals(target.getUniqueId()),"mod.self");
        Player live=target.getPlayer();
        need((!target.isOp()&&(live==null||!live.hasPermission("servercore.mod.protected")))||actor instanceof org.bukkit.command.ConsoleCommandSender||actor.hasPermission("servercore.mod.bypass"),"mod.protected");
    }
    void execute(CommandSender s,String c,String[] a)throws IOException{
        if(c.equals("setjail")){need(a.length==0,"extra.usage");Location loc=player(s).getLocation();need(plugin.safe(loc),"mod.jailunsafe");change(()->store.putLocation("jail",loc));say(s,"extra.saved");return;}
        need(a.length>=1,"extra.usage");OfflinePlayer t=known(s,a[0]);UUID u=t.getUniqueId();String k=base(u);Player live=t.getPlayer();
        if(c.equals("warnings")||c.equals("modhistory")){need(a.length==1,"extra.usage");List<String> rows=store.data.getStringList(k+(c.equals("warnings")?".warnings":".history"));if(rows.isEmpty())say(s,"extra.empty");else rows.subList(Math.max(0,rows.size()-10),rows.size()).forEach(s::sendMessage);return;}
        protect(s,t);
        switch(c){
            case "ban","tempban","mute","tempmute"->{
                boolean temporary=c.startsWith("temp"),ban=c.endsWith("ban");need(!temporary||a.length>=2,"extra.usage");String why=reason(a,temporary?2:1);long until=temporary?System.currentTimeMillis()+duration(a[1],1,31536000)*1000:0;String type=ban?"ban":"mute";
                change(()->{store.data.set(k+"."+type+".until",until);store.data.set(k+"."+type+".why",why);history(u,s.getName(),c+" "+why);});
                (ban?bans:mutes).put(u,new Penalty(until,why));
                if(live!=null){if(ban)live.kickPlayer(plugin.tr("mod.banned").replace("{0}",why));else say(live,"mod.muted",why);}
            }
            case "unban","unmute"->{need(a.length==1,"extra.usage");boolean ban=c.equals("unban");change(()->{store.data.set(k+"."+(ban?"ban":"mute"),null);history(u,s.getName(),c);});(ban?bans:mutes).remove(u);}
            case "warn"->{String why=reason(a,1);change(()->{List<String> list=new ArrayList<>(store.data.getStringList(k+".warnings"));list.add(java.time.Instant.now()+" | "+s.getName()+" | "+why);while(list.size()>100)list.remove(0);store.data.set(k+".warnings",list);history(u,s.getName(),"WARN "+why);});if(live!=null)say(live,"mod.warned",why);}
            case "jail"->{need(a.length==1,"extra.usage");Location jail=store.location("jail");need(jail!=null&&plugin.safe(jail),"mod.jailunsafe");need(!jailed(u),"extra.state");
                if(live!=null){Location old=live.getLocation();need(live.teleport(jail),"mod.jailunsafe");try{change(()->{store.putLocation(k+".release",old);store.data.set(k+".jail",true);history(u,s.getName(),"JAIL");});}catch(IOException ex){live.teleport(old);throw ex;}say(live,"mod.jailed");}
                else change(()->{store.data.set(k+".jail",true);history(u,s.getName(),"JAIL");});
            }
            case "unjail"->{need(a.length==1&&jailed(u),"extra.state");Location release=store.location(k+".release");change(()->{store.data.set(k+".jail",null);store.data.set(k+".release",null);history(u,s.getName(),"UNJAIL");});if(live!=null&&release!=null&&plugin.safe(release))live.teleport(release);}
            default->throw new IllegalArgumentException("extra.usage");
        }
        say(s,"mod.done",c,t.getName());audit(s,c+" "+u);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void login(PlayerLoginEvent e){Penalty b=bans.get(e.getPlayer().getUniqueId());if(b!=null&&b.active())e.disallow(PlayerLoginEvent.Result.KICK_BANNED,plugin.tr("mod.banned").replace("{0}",b.reason));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void chat(AsyncPlayerChatEvent e){Penalty m=mutes.get(e.getPlayer().getUniqueId());if(m!=null&&m.active()){e.setCancelled(true);Player p=e.getPlayer();Bukkit.getScheduler().runTask(plugin,()->{if(p.isOnline())say(p,"mod.muted",m.reason);});}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void pm(PlayerCommandPreprocessEvent e){if(!muted(e.getPlayer()))return;String[] a=e.getMessage().substring(1).split("\\s+");String c=a[0].toLowerCase(Locale.ROOT);c=c.substring(c.lastIndexOf(':')+1);if(c.equals("servercore")&&a.length>1)c=a[1].toLowerCase(Locale.ROOT);
        if(Set.of("msg","tell","w","whisper","reply","r","me","say","mail").contains(c)){e.setCancelled(true);say(e.getPlayer(),"mod.muted",mutes.get(e.getPlayer().getUniqueId()).reason);}}
    @EventHandler public void join(PlayerJoinEvent e){Player p=e.getPlayer();if(jailed(p.getUniqueId()))Bukkit.getScheduler().runTask(plugin,()->{Location l=store.location("jail");if(p.isOnline()&&jailed(p.getUniqueId())&&l!=null&&plugin.safe(l)){p.teleport(l);say(p,"mod.jailed");}});}
    private boolean within(Location l){Location j=store.location("jail");return j!=null&&l!=null&&Objects.equals(l.getWorld(),j.getWorld())&&l.distanceSquared(j)<=100;}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(PlayerMoveEvent e){if(jailed(e.getPlayer().getUniqueId())&&!within(e.getTo()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){if(jailed(e.getPlayer().getUniqueId())&&!within(e.getTo()))e.setCancelled(true);}
    @EventHandler public void respawn(PlayerRespawnEvent e){if(jailed(e.getPlayer().getUniqueId())){Location l=store.location("jail");if(l!=null&&plugin.safe(l))e.setRespawnLocation(l);}}
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==1&&!c.equals("setjail"))return filter(names(s),a[0]);if(a.length==2&&c.startsWith("temp"))return filter(List.of("5m","1h","1d","7d"),a[1]);return List.of();}
}
