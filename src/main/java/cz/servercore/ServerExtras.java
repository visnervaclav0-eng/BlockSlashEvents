package cz.servercore;
import org.bukkit.*;
import org.bukkit.boss.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class ServerExtras extends ModuleSupport implements Listener {
    static final Set<String> COMMANDS=Set.of("announce","schedule","bossbar","backup");
    private BossBar bar;
    private final Map<String,Long> next=new HashMap<>();
    private boolean schedulerFault;
    ServerExtras(ServerCore p)throws Exception{super(p,"server-extra.yml");}
    void start(){refreshBar();Bukkit.getScheduler().runTaskTimer(plugin,this::tick,20,20);}
    void close(){if(bar!=null){bar.removeAll();bar=null;}}
    private void refreshBar(){
        close();if(!store.data.contains("bossbar.text"))return;
        try{String title=color(store.data.getString("bossbar.text",""));BarColor c=BarColor.valueOf(store.data.getString("bossbar.color","BLUE"));bar=Bukkit.createBossBar(title,c,BarStyle.SOLID);bar.setProgress(Math.max(0,Math.min(1,store.data.getDouble("bossbar.progress",1))));for(Player p:Bukkit.getOnlinePlayers())bar.addPlayer(p);}catch(RuntimeException ex){plugin.getLogger().warning("Bossbar settings: "+ex);}
    }
    @EventHandler public void join(PlayerJoinEvent e){if(bar!=null)bar.addPlayer(e.getPlayer());}
    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent e){if(bar!=null)bar.removePlayer(e.getPlayer());}
    private void tick(){
        long now=System.currentTimeMillis();for(String kind:List.of("announcements","jobs"))for(String id:store.keys(kind)){
            String k=kind+"."+id;
            if(kind.equals("jobs")&&(schedulerFault||!plugin.getConfig().getBoolean("extras.scheduled-commands-enabled",false)))continue;
            long seconds=store.data.getLong(k+".interval");if(seconds<30||seconds>604800)continue;
            long due=next.computeIfAbsent(k,x->now+seconds*1000);
            if(now<due)continue;next.put(k,now+seconds*1000);
            String text=store.data.getString(k+".text","");
            if(kind.equals("announcements")){for(Player p:Bukkit.getOnlinePlayers())plugin.tell(p,text);}
            else if(!text.isBlank())try{plugin.getLogger().info("Scheduled console job: "+id);Bukkit.dispatchCommand(Bukkit.getConsoleSender(),text);}catch(RuntimeException ex){schedulerFault=true;plugin.getLogger().severe("Scheduled commands stopped: "+ex);}
        }
    }
    private void console(CommandSender s){need(s instanceof ConsoleCommandSender,"server.console");}
    private void backup(CommandSender s,String name)throws IOException{
        Path root=plugin.getDataFolder().toPath().toAbsolutePath().normalize();Path target=root.resolve("backups").resolve(name+".zip");need(!Files.exists(target),"extra.state");
        Files.createDirectories(target.getParent());Path temp=Files.createTempFile(target.getParent(),"backup-",".tmp");
        long total=0;boolean success=false;try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(temp))){
            // Executed on the primary server thread: module state cannot change during the copy.
            List<Path> files;try(var stream=Files.list(root)){files=stream.filter(x->Files.isRegularFile(x,LinkOption.NOFOLLOW_LINKS)).sorted().toList();}
            need(files.size()<=100,"server.backup.limit");for(Path f:files){String file=f.getFileName().toString();if(file.equals("economy.properties"))continue;if(!(file.endsWith(".yml")||file.endsWith(".properties")||file.equals("blocks.tsv")))continue;long size=Files.size(f);need(size<=64L*1024*1024&&total+size<=64L*1024*1024,"server.backup.limit");total+=size;zip.putNextEntry(new ZipEntry(file));Files.copy(f,zip);zip.closeEntry();}
            byte[] economy=plugin.economyBackup();need(total+economy.length<=64L*1024*1024,"server.backup.limit");zip.putNextEntry(new ZipEntry("economy.properties"));zip.write(economy);zip.closeEntry();
            success=true;
        }finally{if(!success)Files.deleteIfExists(temp);}
        try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
        say(s,"server.backup.saved",name+".zip");audit(s,"BACKUP "+name);
    }
    void execute(CommandSender s,String c,String[] a)throws IOException{
        need(a.length>=1,"extra.usage");String op=a[0].toLowerCase(Locale.ROOT);
        switch(c){
            case "announce","schedule"->{boolean job=c.equals("schedule");if(job)console(s);String root=job?"jobs":"announcements";
                if(op.equals("list")){need(a.length==1,"extra.usage");say(s,"world.list",String.join(", ",store.keys(root)));return;}
                if(op.equals("add")){need(a.length>=4,"extra.usage");String name=id(a[1]),k=root+"."+name;need(!store.data.contains(k)&&store.keys(root).size()<50,"extra.state");long seconds=duration(a[2],30,604800);String text=shortText(a,3,300);if(job){need(plugin.getConfig().getBoolean("extras.scheduled-commands-enabled",false),"extra.disabled");need(!text.startsWith("/")&&!text.isBlank(),"extra.usage");}
                    change(()->{store.data.set(k+".interval",seconds);store.data.set(k+".text",text);});next.remove(k);}
                else if(op.equals("remove")){need(a.length==2,"extra.usage");String k=root+"."+id(a[1]);need(store.data.contains(k),"extra.state");change(()->store.data.set(k,null));next.remove(k);}
                else throw new IllegalArgumentException("extra.usage");}
            case "bossbar"->{if(op.equals("clear")){need(a.length==1,"extra.usage");change(()->store.data.set("bossbar",null));}
                else if(op.equals("set")){need(a.length>=4,"extra.usage");BarColor color=BarColor.valueOf(a[1].toUpperCase(Locale.ROOT));int percent=integer(a[2],0,100);String title=shortText(a,3,120);change(()->{store.data.set("bossbar.text",title);store.data.set("bossbar.color",color.name());store.data.set("bossbar.progress",percent/100.0);});}else throw new IllegalArgumentException("extra.usage");refreshBar();}
            case "backup"->{console(s);if(op.equals("create")){need(a.length==3&&a[2].equalsIgnoreCase("confirm"),"extra.usage");backup(s,id(a[1]));return;}if(op.equals("list")){need(a.length==1,"extra.usage");Path dir=plugin.getDataFolder().toPath().resolve("backups");if(!Files.isDirectory(dir)){say(s,"extra.empty");return;}try(var stream=Files.list(dir)){say(s,"world.list",String.join(", ",stream.filter(x->Files.isRegularFile(x)&&x.getFileName().toString().endsWith(".zip")).map(x->x.getFileName().toString()).sorted().limit(100).toList()));}return;}throw new IllegalArgumentException("extra.usage");}
            default->throw new IllegalArgumentException("extra.usage");
        }
        say(s,"extra.saved");audit(s,c+" "+op);
    }
    List<String> tabs(CommandSender s,String c,String[] a){if((c.equals("schedule")||c.equals("backup"))&&!(s instanceof ConsoleCommandSender))return List.of();if(a.length==1)return filter(switch(c){case "announce","schedule"->List.of("add","remove","list");case "bossbar"->List.of("set","clear");case "backup"->List.of("create","list");default->List.of();},a[0]);if(a.length==2){if(c.equals("bossbar")&&a[0].equalsIgnoreCase("set"))return filter(Arrays.stream(BarColor.values()).map(Enum::name).toList(),a[1]);if(a[0].equalsIgnoreCase("remove")&&Set.of("announce","schedule").contains(c))return filter(store.keys(c.equals("announce")?"announcements":"jobs"),a[1]);}if(a.length==3&&c.equals("backup"))return filter(List.of("confirm"),a[2]);return List.of();}
}
