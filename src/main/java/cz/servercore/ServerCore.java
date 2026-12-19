package cz.servercore;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import java.util.*;
import java.util.stream.Collectors;

public final class ServerCore extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private Store store;
    private Messages messages;
    private EconomyModule economy;
    private KitsModule kits;
    private PriorityModule priorities;
    private ItemModule items;
    private InventoryModule inventories;
    private BlockLogModule blocklog;
    private ModerationModule moderation;
    private PlayerExtras playerExtras;
    private WorldExtras worldExtras;
    private ServerExtras serverExtras;
    private Runnable closePlaceholders;
    private volatile boolean showDomain;
    private final Map<UUID,Long> flightUntil=new HashMap<>(), cooldowns=new HashMap<>();
    private final Map<UUID,Location> previous=new HashMap<>(), death=new HashMap<>();
    private final Set<UUID> managedFlight=new HashSet<>(), god=new HashSet<>(), vanished=new HashSet<>(), blockedRequests=new HashSet<>(), frozen=new HashSet<>(), mutedPm=new HashSet<>();
    private final Map<UUID,UUID> replies=new HashMap<>();
    private final Map<UUID,Request> requests=new HashMap<>();
    private final Map<UUID,BukkitTask> pending=new HashMap<>();
    private record Request(UUID from, boolean here, long expiry) {}
    @Override public void onEnable(){
        saveDefaultConfig();
        getConfig().options().copyDefaults(true); saveConfig();
        showDomain=getConfig().getBoolean("commands.show-domain",false);
        messages=new Messages(this);
        try { messages.reload(); store=new Store(getDataFolder().toPath().resolve("data.yml")); economy=new EconomyModule(this); kits=new KitsModule(this); priorities=new PriorityModule(this); items=new ItemModule(this); inventories=new InventoryModule(this); blocklog=new BlockLogModule(this); moderation=new ModerationModule(this); playerExtras=new PlayerExtras(this,economy,moderation); worldExtras=new WorldExtras(this); serverExtras=new ServerExtras(this); }
        catch(Exception ex){getLogger().severe(tr("Nelze načíst data.yml: ")+ex);getServer().getPluginManager().disablePlugin(this);return;}
        for(String name:getDescription().getCommands().keySet()) {
            PluginCommand c=Objects.requireNonNull(getCommand(name)); c.setExecutor(this); c.setTabCompleter(this);
        }
        refreshCommandMessages();
        if(getConfig().getBoolean("economy.vault-provider",true)&&getServer().getPluginManager().isPluginEnabled("Vault")) {
            try{VaultBridge.register(this,economy);getLogger().info("Vault economy provider registered.");}
            catch(LinkageError|RuntimeException ex){getLogger().warning("Vault registration failed: "+ex);}
        }
        if(getServer().getPluginManager().isPluginEnabled("PlaceholderAPI"))try{closePlaceholders=CorePlaceholders.connect(this,economy);}catch(LinkageError|RuntimeException ex){getLogger().warning("PlaceholderAPI registration failed: "+ex);}
        getServer().getPluginManager().registerEvents(this,this);
        getServer().getPluginManager().registerEvents(economy,this);
        getServer().getPluginManager().registerEvents(kits,this);
        getServer().getPluginManager().registerEvents(priorities,this);
        getServer().getPluginManager().registerEvents(items,this);
        getServer().getPluginManager().registerEvents(inventories,this);
        getServer().getPluginManager().registerEvents(blocklog,this);
        for(Listener module:List.of(moderation,playerExtras,worldExtras,serverExtras))getServer().getPluginManager().registerEvents(module,this);
        playerExtras.start();worldExtras.start();serverExtras.start();
        getServer().getScheduler().runTask(this,this::refreshCommandTrees);
        getServer().getScheduler().runTaskTimer(this,this::tick,20,20);
        for(Player p:Bukkit.getOnlinePlayers()) {restore(p);economy.join(p);}
        getLogger().info(tr("ServerCore 0.5.1 aktivní"));
    }
    @Override public void onDisable(){
        if(closePlaceholders!=null)closePlaceholders.run();
        if(playerExtras!=null)playerExtras.close();if(worldExtras!=null)worldExtras.close();if(serverExtras!=null)serverExtras.close();
        if(kits!=null)kits.closeMenus();
        if(inventories!=null)inventories.closeMenus();
        getServer().getServicesManager().unregisterAll(this);
        pending.values().forEach(BukkitTask::cancel); pending.clear();
        for(Player p:Bukkit.getOnlinePlayers()) {if(flightUntil.containsKey(p.getUniqueId())||managedFlight.contains(p.getUniqueId())) naturalFlight(p); for(Player v:Bukkit.getOnlinePlayers()) p.showPlayer(this,v);}
        if(store!=null)try{store.save();}catch(Exception ex){getLogger().severe(tr("Uložení selhalo: ")+ex);}
    }
    String tr(String key){return messages==null?key:messages.text(key);}
    void tell(CommandSender s,String text){s.sendMessage(ChatColor.translateAlternateColorCodes('&',getConfig().getString("prefix","&8[&bServerCore&8] &7")+text));}
    private void require(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
    private void perm(CommandSender s,String node){require(s.hasPermission(node),tr("&cNemáš oprávnění: ")+node);}
    private String path(Player p){return "players."+p.getUniqueId();}
    private Player self(CommandSender s){require(s instanceof Player,tr("Tento příkaz vyžaduje hráče."));return (Player)s;}
    private Player online(CommandSender s,String name){Player p=Bukkit.getPlayerExact(name);require(p!=null&&(!(s instanceof Player viewer)||viewer.canSee(p)),tr("Hráč není online."));return p;}
    private Player target(CommandSender s,String cmd,String[] a,int i){
        if(a.length<=i)return self(s);
        Player p=online(s,a[i]); if(!p.equals(s))perm(s,"servercore.command."+cmd+".others");return p;
    }
    private void args(String[] a,int min,int max,String usage){require(a.length>=min&&a.length<=max,tr("Použití: ")+usage);}
    private void save(){try{store.save();}catch(Exception ex){getLogger().severe(tr("Chyba ukládání dat: ")+ex);throw new IllegalArgumentException(tr("Data se nepodařilo uložit na disk. Kontaktuj administrátora."));}}
    private boolean creativeFlight(Player p){return p.getGameMode()==GameMode.CREATIVE||p.getGameMode()==GameMode.SPECTATOR;}
    private void naturalFlight(Player p){if(!creativeFlight(p)){p.setFlying(false);p.setAllowFlight(false);}}
    private void flight(Player p,boolean on){
        if(on){p.setAllowFlight(true);managedFlight.add(p.getUniqueId());} else {naturalFlight(p);managedFlight.remove(p.getUniqueId());}
        if(getConfig().getBoolean("movement.persist-flight")){store.data.set(path(p)+".flight",on);save();}
    }
    private void restore(Player p){
        if(getConfig().getBoolean("movement.persist-speeds",true)){
            for(boolean f:new boolean[]{true,false}){String key=path(p)+(f?".flyspeed":".walkspeed");if(!store.data.contains(key))continue;double n=store.data.getDouble(key,1);if(Double.isFinite(n)&&n>=0&&n<=10){if(f)p.setFlySpeed(Rules.speed(n,true));else p.setWalkSpeed(Rules.speed(n,false));}}
        }
        if(getConfig().getBoolean("movement.persist-flight")&&store.data.getBoolean(path(p)+".flight")){p.setAllowFlight(true);managedFlight.add(p.getUniqueId());}
    }
    private void tick(){long now=System.currentTimeMillis();
        flightUntil.entrySet().removeIf(e->{if(e.getValue()>now)return false;Player p=Bukkit.getPlayer(e.getKey());if(p!=null){naturalFlight(p);tell(p,tr("Dočasné létání vypršelo."));}return true;});
        requests.values().removeIf(r->r.expiry()<now);cooldowns.values().removeIf(t->t<=now);
    }
    private void speed(CommandSender s,String cmd,String[] a){
        boolean f=cmd.equals("flyspeed");int i=0;
        if(cmd.equals("speed")){
            if(a.length>0&&(a[0].equalsIgnoreCase("fly")||a[0].equalsIgnoreCase("walk"))){f=a[0].equalsIgnoreCase("fly");i++;}
            else {args(a,1,2,tr("/speed <0–10|reset> [hráč]"));f=target(s,cmd,a,1).isFlying();}
        }
        require(a.length>=i+1&&a.length<=i+2,tr("Použití: /")+cmd+tr(" <0–10|reset> [hráč]"));
        Player p=target(s,cmd,a,i+1);double n=a[i].equalsIgnoreCase("reset")?1:Double.parseDouble(a[i]);float v=Rules.speed(n,f);
        String specific=f?"flyspeed":"walkspeed";
        if(n>1&&!s.hasPermission("servercore.command."+cmd+".unlimited")){boolean allowed=false;for(int level=(int)Math.ceil(n);level<=10;level++)if(s.hasPermission("servercore.command."+cmd+".level."+level)){allowed=true;break;}require(allowed,tr("Nemáš oprávnění pro tuto rychlost."));}
        if(f)p.setFlySpeed(v);else p.setWalkSpeed(v);
        if(getConfig().getBoolean("movement.persist-speeds",true)){store.data.set(path(p)+"."+specific,n);save();}
        tell(s,tr("Rychlost ")+(f?tr("létání"):tr("chůze"))+tr(" hráče ")+p.getName()+": &b"+n+"&7/10");
        if(!p.equals(s))tell(p,tr("Rychlost ")+(f?tr("létání"):tr("chůze"))+tr(" nastavena na &b")+n);
    }
    @Override public boolean onCommand(CommandSender s,Command command,String label,String[] a){String c=command.getName().toLowerCase(Locale.ROOT);
        try{
            if(c.equals("servercore")){core(s,a);return true;}
            perm(s,"servercore.command."+c);
            if(c.equals("primlaungugage")){primaryLanguage(s,a);return true;}
            if(EconomyModule.COMMANDS.contains(c)){economy.execute(s,c,a);return true;}
            if(c.equals("kits")){kits.execute(s,a);return true;}
            if(c.equals("showdomain")){domainCommand(s,a);return true;}
            if(c.equals("priority")){priorities.execute(s,a);return true;}
            if(ItemModule.COMMANDS.contains(c)){items.execute(s,c,a);return true;}
            if(InventoryModule.COMMANDS.contains(c)){inventories.execute(s,c,a);return true;}
            if(c.equals("blocklog")){blocklog.execute(s,a);return true;}
            if(ModerationModule.COMMANDS.contains(c)){moderation.execute(s,c,a);return true;}
            if(PlayerExtras.COMMANDS.contains(c)){playerExtras.execute(s,c,a);return true;}
            if(WorldExtras.COMMANDS.contains(c)){worldExtras.execute(s,c,a);return true;}
            if(ServerExtras.COMMANDS.contains(c)){serverExtras.execute(s,c,a);return true;}
            switch(c){
                case "fly" -> {args(a,0,2,tr("/fly [on|off] [hráč]"));boolean explicit=a.length>0&&(a[0].equalsIgnoreCase("on")||a[0].equalsIgnoreCase("off"));require(explicit||a.length<=1,tr("Použití: /fly [on|off] [hráč]"));Player p=target(s,c,a,explicit?1:0);boolean on=explicit?a[0].equalsIgnoreCase("on"):!p.getAllowFlight();require(on||!creativeFlight(p),tr("Creative/Spectator má vlastní létání."));flightUntil.remove(p.getUniqueId());flight(p,on);tell(s,p.getName()+tr(": létání ")+(on?tr("&azapnuto"):tr("&cvypnuto")));if(!p.equals(s))tell(p,tr("Létání ")+(on?tr("zapnuto"):tr("vypnuto")));}
                case "tfly" -> {args(a,1,2,tr("/tfly <čas> [hráč]"));Player p=target(s,c,a,1);long seconds=Rules.seconds(a[0]);require(seconds>0&&seconds<=Math.min(86400,getConfig().getLong("movement.max-temporary-flight-seconds",86400)),tr("Nepovolená délka létání."));require(!p.getAllowFlight()||flightUntil.containsKey(p.getUniqueId()),tr("Hráč už má trvalé létání."));p.setAllowFlight(true);flightUntil.put(p.getUniqueId(),System.currentTimeMillis()+seconds*1000);tell(s,tr("Dočasné létání: ")+p.getName()+" ("+seconds+" s).");}
                case "speed","flyspeed","walkspeed" -> speed(s,c,a);
                case "heal","feed","god","ungod","ext","repair","clear","ping","pos","glow","kill","vanish","freeze" -> simple(s,c,a);
                case "gm","gmc","gms","gma","gmsp" -> {boolean general=c.equals("gm");args(a,general?1:0,general?2:1,"/"+c+(general?tr(" <režim>"):"")+tr(" [hráč]"));String mode=general?a[0].toLowerCase(Locale.ROOT):c.substring(2);GameMode gm=switch(mode){case "s","0","survival"->GameMode.SURVIVAL;case "c","1","creative"->GameMode.CREATIVE;case "a","2","adventure"->GameMode.ADVENTURE;case "sp","3","spectator"->GameMode.SPECTATOR;default->throw new IllegalArgumentException(tr("Neznámý herní režim."));};Player p=target(s,c,a,general?1:0);p.setGameMode(gm);tell(s,p.getName()+": "+tr("gm."+gm.name()));}
                case "tp","tphere","tppos","back","dback","spawn","setspawn","home","homes","sethome","delhome","renamehome","warp","warps","setwarp","delwarp","renamewarp","top" -> teleportCommand(s,c,a);
                case "tpa","tpahere","tpaccept","tpdeny","tpcancel","tptoggle" -> requestCommand(s,c,a);
                case "day","night","sun","rain","storm" -> {args(a,0,1,"/"+c+tr(" [svět]"));World w=a.length==0?self(s).getWorld():Bukkit.getWorld(a[0]);require(w!=null,tr("Svět není načten."));switch(c){case "day"->w.setTime(1000);case "night"->w.setTime(13000);case "sun"->{w.setStorm(false);w.setThundering(false);}case "rain"->{w.setStorm(true);w.setThundering(false);}default->{w.setStorm(true);w.setThundering(true);}}tell(s,tr("Nastaveno ve světě ")+w.getName());}
                case "workbench","enderchest","trash","hat" -> inventory(s,c,a);
                case "msg","reply","msgtoggle","broadcast" -> chat(s,c,a);
                case "kick" -> {args(a,1,100,tr("/kick <hráč> [důvod]"));Player p=online(s,a[0]);require(!p.hasPermission("servercore.protect.kick")||s.hasPermission("servercore.bypass.protection"),tr("Hráč je chráněn."));String why=a.length>1?join(a,1):tr("Vyhozen administrátorem.");p.kickPlayer(why);tell(s,tr("Hráč vyhozen."));getLogger().info(s.getName()+" kick "+p.getName());}
                default -> throw new IllegalArgumentException(tr("Neznámý příkaz."));
            }
        }catch(IllegalArgumentException ex){tell(s,"&c"+(ex instanceof NumberFormatException?tr("Zadej platné číslo."):tr(ex.getMessage()==null?"Neznámý příkaz.":ex.getMessage())));}
        catch(java.io.IOException ex){getLogger().warning("I/O error /"+c+": "+ex);tell(s,"&c"+tr(c.equals("kits")?"kits.io":c.equals("showdomain")?"domain.io":c.equals("priority")?"priority.io":(InventoryModule.COMMANDS.contains(c)||c.equals("clear"))?"inv.io":(ModerationModule.COMMANDS.contains(c)||PlayerExtras.COMMANDS.contains(c)||WorldExtras.COMMANDS.contains(c)||ServerExtras.COMMANDS.contains(c))?"extra.io":"eco.save"));}
        catch(Exception ex){getLogger().warning("Chyba /"+c+": "+ex);tell(s,tr("&cPříkaz selhal. Zkontroluj konzoli."));}
        return true;
    }
    private void core(CommandSender s,String[] a) throws java.io.IOException {
        if(a.length==0||a[0].equalsIgnoreCase("help")){tell(s,tr("ServerCore 0.5.1 | dostupné příkazy:"));tell(s,getDescription().getCommands().keySet().stream().filter(c->c.equals("servercore")||s.hasPermission("servercore.command."+c)).map(c->"/"+c).sorted().collect(Collectors.joining(", ")));return;}
        if(a[0].equalsIgnoreCase("version")){tell(s,"ServerCore 0.5.1");return;}
        if(a[0].equalsIgnoreCase("reload")){perm(s,"servercore.command.reload");reloadConfig();priorities.reload();showDomain=getConfig().getBoolean("commands.show-domain",false);messages.reload();kits.closeMenus();inventories.closeMenus();refreshCommandMessages();refreshCommandTrees();tell(s,tr("Konfigurace načtena."));return;}
        String name=a[0].toLowerCase(Locale.ROOT);PluginCommand sub=getCommand(name);require(sub!=null&&!sub.getName().equals("servercore"),tr("Neznámý příkaz. /servercore help"));onCommand(s,sub,name,Arrays.copyOfRange(a,1,a.length));
    }
    private void refreshCommandTrees(){
        for(Player player:Bukkit.getOnlinePlayers())player.updateCommands();
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void filterCommandTree(PlayerCommandSendEvent event){
        CommandVisibility.filter(event.getCommands(),showDomain);
    }
    private void domainCommand(CommandSender sender,String[] args)throws java.io.IOException {
        require(args.length<=1,"domain.usage");
        if(args.length==0){tell(sender,tr("domain.current").replace("{0}",Boolean.toString(showDomain)));return;}
        boolean value=CommandVisibility.parse(args[0]);
        Object old=getConfig().get("commands.show-domain");
        getConfig().set("commands.show-domain",value);
        try{saveSettings();}catch(java.io.IOException ex){getConfig().set("commands.show-domain",old);throw ex;}
        showDomain=value;
        refreshCommandTrees();
        tell(sender,tr(value?"domain.shown":"domain.hidden"));
        getLogger().info(sender.getName()+" set commands.show-domain="+value);
    }
    private void refreshCommandMessages(){
        for(var entry:getDescription().getCommands().entrySet()){
            PluginCommand c=getCommand(entry.getKey());if(c==null)continue;
            Object desc=entry.getValue().get("description");if(desc!=null)c.setDescription(tr(desc.toString()));
            c.setPermissionMessage(ChatColor.translateAlternateColorCodes('&',tr("eco.permission")));
        }
    }
    void saveSettings() throws java.io.IOException {
        var target=getDataFolder().toPath().resolve("config.yml");
        var tmp=java.nio.file.Files.createTempFile(target.getParent(),"config-",".tmp");
        try{getConfig().save(tmp.toFile());java.nio.file.Files.move(tmp,target,java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
        finally{try{java.nio.file.Files.deleteIfExists(tmp);}catch(java.io.IOException ignored){}}
    }
    private void primaryLanguage(CommandSender s,String[] a) throws java.io.IOException {
        if(a.length==0){tell(s,tr("language.current").replace("{0}",messages.current()));return;}
        require(a.length==1,tr("language.usage"));String code=a[0].toUpperCase(Locale.ROOT);
        require(Messages.LANGUAGES.contains(code),tr("language.usage"));
        String old=messages.current();getConfig().set("primary-language",code);
        try{saveSettings();}catch(java.io.IOException ex){getConfig().set("primary-language",old);throw ex;}
        messages.select(code);kits.closeMenus();inventories.closeMenus();refreshCommandMessages();tell(s,tr("language.changed"));
        getLogger().info(s.getName()+" set primary language to "+code);
    }
    private void simple(CommandSender s,String c,String[] a) throws java.io.IOException {args(a,0,1,"/"+c+tr(" [hráč]"));Player p=target(s,c,a,0);UUID id=p.getUniqueId();
        switch(c){
            case "heal" -> {p.setHealth(p.getMaxHealth());p.setFireTicks(0);}
            case "feed" -> {p.setFoodLevel(20);p.setSaturation(20);}
            case "god" -> {if(!god.add(id))god.remove(id);tell(s,p.getName()+": "+tr("god.status")+" "+tr(Boolean.toString(god.contains(id))));return;}
            case "ungod" -> god.remove(id);
            case "ext" -> p.setFireTicks(0);
            case "kill" -> p.setHealth(0);
            case "glow" -> {p.setGlowing(!p.isGlowing());tell(s,p.getName()+": "+tr("glow.status")+" "+tr(Boolean.toString(p.isGlowing())));return;}
            case "freeze" -> {if(!frozen.add(id))frozen.remove(id);tell(s,p.getName()+": "+tr("freeze.status")+" "+tr(Boolean.toString(frozen.contains(id))));return;}
            case "vanish" -> {if(!vanished.add(id))vanished.remove(id);updateVisibility();tell(s,p.getName()+": "+tr("vanish.status")+" "+tr(Boolean.toString(vanished.contains(id))));return;}
            case "clear" -> {inventories.backupBeforeClear(p);p.getInventory().clear();p.getInventory().setArmorContents(new ItemStack[4]);p.getInventory().setItemInOffHand(null);}
            case "repair" -> {ItemStack item=p.getInventory().getItemInMainHand();require(item.getItemMeta() instanceof Damageable,tr("Předmět nelze opravit."));Damageable m=(Damageable)item.getItemMeta();m.setDamage(0);item.setItemMeta(m);}
            case "ping" -> {tell(s,p.getName()+": "+p.getPing()+" ms");return;}
            case "pos" -> {Location l=p.getLocation();tell(s,p.getName()+": "+l.getWorld().getName()+" "+l.getBlockX()+", "+l.getBlockY()+", "+l.getBlockZ());return;}
        }tell(s,tr("&aHotovo: /")+c+" – "+p.getName());if(!p.equals(s))tell(p,tr("Použit příkaz /")+c);
    }
    private void updateVisibility(){for(Player v:Bukkit.getOnlinePlayers())for(Player p:Bukkit.getOnlinePlayers())if(!v.equals(p)){if(vanished.contains(p.getUniqueId())&&!v.hasPermission("servercore.vanish.see"))v.hidePlayer(this,p);else v.showPlayer(this,p);}}
    private String join(String[] a,int n){return String.join(" ",Arrays.copyOfRange(a,n,a.length));}
    private void chat(CommandSender s,String c,String[] a){switch(c){
        case "broadcast"->{args(a,1,100,tr("/broadcast <text>"));for(Player p:Bukkit.getOnlinePlayers())tell(p,tr("&eOznámení: &f")+join(a,0));getLogger().info("Broadcast: "+join(a,0));}
        case "msgtoggle"->{args(a,0,0,"/msgtoggle");Player p=self(s);if(!mutedPm.add(p.getUniqueId()))mutedPm.remove(p.getUniqueId());tell(s,tr("Soukromé zprávy ")+(mutedPm.contains(p.getUniqueId())?tr("vypnuty"):tr("zapnuty")));}
        default->{Player p=self(s);require(!moderation.muted(p),"mod.chatblocked");Player other;String text;if(c.equals("msg")){args(a,2,100,tr("/msg <hráč> <text>"));other=online(s,a[0]);text=join(a,1);}else{args(a,1,100,tr("/reply <text>"));UUID id=replies.get(p.getUniqueId());require(id!=null,tr("Nemáš komu odpovědět."));other=Bukkit.getPlayer(id);require(other!=null&&p.canSee(other),tr("Hráč není online."));text=join(a,0);}require(!mutedPm.contains(other.getUniqueId()),tr("Hráč má zprávy vypnuté."));p.sendMessage(tr("§7[Já → ")+other.getName()+"] §f"+text);other.sendMessage("§7["+p.getName()+tr(" → Já] §f")+text);replies.put(p.getUniqueId(),other.getUniqueId());replies.put(other.getUniqueId(),p.getUniqueId());}
    }}
    private void inventory(CommandSender s,String c,String[] a){args(a,0,c.equals("enderchest")?1:0,"/"+c);Player p=self(s);switch(c){case "workbench"->p.openWorkbench(null,true);case "enderchest"->{Player t=target(s,c,a,0);p.openInventory(t.getEnderChest());}case "trash"->p.openInventory(Bukkit.createInventory(null,54,tr("Odpadkový koš")));case "hat"->{ItemStack main=p.getInventory().getItemInMainHand();require(!main.getType().isAir()&&main.getAmount()==1,tr("Drž v ruce jeden předmět."));ItemStack old=p.getInventory().getHelmet();p.getInventory().setHelmet(main.clone());p.getInventory().setItemInMainHand(old);tell(s,tr("Klobouk nasazen."));}}}
    private void teleportCommand(CommandSender s,String c,String[] a){
        switch(c){
            case "tp"->{args(a,1,2,tr("/tp <cíl> nebo /tp <hráč> <cíl>"));Player p=a.length==1?self(s):target(s,c,a,0);go(s,p,online(s,a[a.length-1]).getLocation());}
            case "tphere"->{args(a,1,1,tr("/tphere <hráč>"));Player p=target(s,c,a,0);go(s,p,self(s).getLocation());}
            case "tppos"->{args(a,3,4,tr("/tppos <x> <y> <z> [svět]"));Player p=self(s);World w=a.length==4?Bukkit.getWorld(a[3]):p.getWorld();require(w!=null,tr("Svět není načten."));double x=Double.parseDouble(a[0]),y=Double.parseDouble(a[1]),z=Double.parseDouble(a[2]);require(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z),tr("Neplatné souřadnice."));go(s,p,new Location(w,x,y,z,p.getLocation().getYaw(),p.getLocation().getPitch()));}
            case "back","dback"->{args(a,0,0,"/"+c);Player p=self(s);Location loc=(c.equals("back")?previous:death).get(p.getUniqueId());require(loc!=null,tr("Žádná uložená pozice."));go(s,p,loc);}
            case "spawn"->{args(a,0,1,tr("/spawn [hráč]"));Player p=target(s,c,a,0);Location loc=store.location("spawn");if(loc==null)loc=p.getWorld().getSpawnLocation();go(s,p,loc);}
            case "setspawn"->{args(a,0,0,"/setspawn");store.putLocation("spawn",self(s).getLocation());save();tell(s,tr("Spawn uložen."));}
            case "top"->{args(a,0,0,"/top");Player p=self(s);Location loc=p.getLocation();int y=loc.getWorld().getHighestBlockYAt(loc)+1;loc.setY(y);go(s,p,loc);}
            case "home","homes","sethome","delhome","renamehome" -> homes(s,c,a);
            default -> warps(s,c,a);
        }
    }
    private void homes(CommandSender s,String c,String[] a){Player p=self(s);String root=path(p)+".homes";Set<String> names=store.keys(root);
        if(c.equals("homes")){args(a,0,0,"/homes");tell(s,tr("Domovy: ")+String.join(", ",names));return;}
        if(c.equals("renamehome")){args(a,2,2,tr("/renamehome <starý> <nový>"));rename(s,root,a);return;}
        args(a,c.equals("delhome")?1:0,1,"/"+c+tr(" [název]"));String name=Rules.name(a.length==0?"home":a[0]);String key=root+"."+name;
        switch(c){case "sethome"->{int max=Math.max(0,Math.min(1000,getConfig().getInt("homes.maximum-limit",100)));int limit=Math.min(max,Math.max(0,getConfig().getInt("homes.default-limit",3)));if(s.hasPermission("servercore.homes.unlimited"))limit=Integer.MAX_VALUE;else for(int i=1;i<=max;i++)if(s.hasPermission("servercore.homes."+i))limit=Math.max(limit,i);require(names.contains(name)||names.size()<limit,tr("Dosáhl jsi limitu domovů."));store.putLocation(key,p.getLocation());save();tell(s,tr("Domov uložen: ")+name);}
            case "delhome"->{require(names.contains(name),tr("Domov neexistuje."));store.data.set(key,null);save();tell(s,tr("Domov odstraněn."));}
            default->{Location loc=store.location(key);require(loc!=null,tr("Domov neexistuje nebo svět není načten."));go(s,p,loc);}}
    }
    private void warps(CommandSender s,String c,String[] a){String root="warps";Set<String> names=store.keys(root);
        if(c.equals("warps")||(c.equals("warp")&&a.length==0)){args(a,0,0,"/warps");tell(s,tr("Warpy: ")+names.stream().filter(n->warpAllowed(s,n)).collect(Collectors.joining(", ")));return;}
        if(c.equals("renamewarp")){args(a,2,2,tr("/renamewarp <starý> <nový>"));rename(s,root,a);return;}
        args(a,1,1,"/"+c+tr(" <název>"));String name=Rules.name(a[0]);String key=root+"."+name;
        switch(c){case "setwarp"->{store.putLocation(key,self(s).getLocation());save();tell(s,tr("Warp uložen: ")+name);}
            case "delwarp"->{require(names.contains(name),tr("Warp neexistuje."));store.data.set(key,null);save();tell(s,tr("Warp odstraněn."));}
            default->{require(warpAllowed(s,name),tr("Nemáš přístup k warpu."));Location loc=store.location(key);require(loc!=null,tr("Warp neexistuje nebo svět není načten."));go(s,self(s),loc);}}
    }
    private boolean warpAllowed(CommandSender s,String name){return s.hasPermission("servercore.warp.all")||s.hasPermission("servercore.warp."+name);}
    private void rename(CommandSender s,String root,String[] a){String old=Rules.name(a[0]),name=Rules.name(a[1]);require(!store.keys(root).contains(name),tr("Nový název už existuje."));Location loc=store.location(root+"."+old);require(loc!=null,tr("Původní pozice neexistuje nebo svět není načten."));store.putLocation(root+"."+name,loc);store.data.set(root+"."+old,null);save();tell(s,tr("Přejmenováno."));}
    private void requestCommand(CommandSender s,String c,String[] a){Player p=self(s);UUID id=p.getUniqueId();long now=System.currentTimeMillis();
        switch(c){
            case "tpa","tpahere"->{args(a,1,1,"/"+c+tr(" <hráč>"));Player other=online(s,a[0]);require(!p.equals(other),tr("Nemůžeš poslat žádost sobě."));require(!blockedRequests.contains(other.getUniqueId()),tr("Hráč nepřijímá žádosti."));Request old=requests.get(other.getUniqueId());require(old==null||old.expiry()<now,tr("Hráč už má aktivní žádost."));int secs=Math.max(5,Math.min(300,getConfig().getInt("teleport.request-seconds",60)));requests.put(other.getUniqueId(),new Request(id,c.equals("tpahere"),now+secs*1000L));tell(s,tr("Žádost odeslána."));tell(other,p.getName()+(c.equals("tpahere")?tr(" tě žádá o teleport k němu."):tr(" se chce teleportovat k tobě.")));tell(other,tr("/tpaccept nebo /tpdeny (")+secs+" s)");}
            case "tpaccept","tpdeny"->{args(a,0,0,"/"+c);Request r=requests.remove(id);require(r!=null&&r.expiry()>=now,tr("Nemáš aktivní žádost."));Player from=Bukkit.getPlayer(r.from());require(from!=null,tr("Žadatel se odpojil."));if(c.equals("tpdeny")){tell(p,tr("Odmítnuto."));tell(from,tr("Žádost odmítnuta."));}else{require(from.hasPermission("servercore.command."+(r.here()?"tpahere":"tpa")),tr("Žadatel již nemá oprávnění."));Player mover=r.here()?p:from;Player dest=r.here()?from:p;go(mover,mover,dest.getLocation());tell(p,tr("Žádost přijata."));}}
            case "tpcancel"->{args(a,0,0,"/tpcancel");boolean removed=requests.entrySet().removeIf(e->e.getValue().from().equals(id));BukkitTask task=pending.remove(id);if(task!=null)task.cancel();tell(p,removed||task!=null?tr("Teleport zrušen."):tr("Žádný čekající teleport."));}
            case "tptoggle"->{args(a,0,0,"/tptoggle");if(!blockedRequests.add(id))blockedRequests.remove(id);if(blockedRequests.contains(id))requests.remove(id);tell(p,tr("Příjem žádostí ")+(blockedRequests.contains(id)?tr("vypnut"):tr("zapnut")));}
        }
    }
    boolean safe(Location l){World w=l.getWorld();if(w==null||!Double.isFinite(l.getX())||!Double.isFinite(l.getY())||!Double.isFinite(l.getZ())||Math.abs(l.getX())>29999984||Math.abs(l.getZ())>29999984||l.getY()<w.getMinHeight()+1||l.getY()>=w.getMaxHeight()-1||!w.getWorldBorder().isInside(l))return false;
        if(!getConfig().getBoolean("teleport.safe-destinations",true))return true;
        // Synchronous chunk generation is deliberately avoided for player teleports.
        if(!w.isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4))return false;
        Block feet=l.getBlock(),head=feet.getRelative(0,1,0),floor=feet.getRelative(0,-1,0);
        return feet.isPassable()&&head.isPassable()&&!feet.isLiquid()&&!head.isLiquid()&&!hazard(feet.getType())&&!hazard(head.getType())&&floor.getType().isSolid()&&!hazard(floor.getType());
    }
    private boolean hazard(Material m){String n=m.name();return Set.of("LAVA","FIRE","SOUL_FIRE","CACTUS","MAGMA_BLOCK","CAMPFIRE","SOUL_CAMPFIRE","SWEET_BERRY_BUSH","WITHER_ROSE","POWDER_SNOW","POINTED_DRIPSTONE","NETHER_PORTAL","END_PORTAL").contains(n);}
    byte[] economyBackup()throws java.io.IOException{return economy.ledger.exportSnapshot();}
    void beginChargedFlight(Player p,int seconds){p.setAllowFlight(true);flightUntil.put(p.getUniqueId(),System.currentTimeMillis()+seconds*1000L);}
    void extraTeleport(Player p,Location dest){require(!frozen.contains(p.getUniqueId())&&!moderation.jailed(p.getUniqueId()),"extra.state");require(safe(dest),"mod.jailunsafe");require(!pending.containsKey(p.getUniqueId()),"extra.state");Location old=p.getLocation();require(p.teleport(dest),"extra.state");previous.put(p.getUniqueId(),old);}
    private void go(CommandSender actor,Player p,Location loc){
        require(safe(loc),tr("Cíl není bezpečný nebo chunk není načten."));UUID id=p.getUniqueId();require(!frozen.contains(id),tr("Hráč je zmrazen."));long now=System.currentTimeMillis();
        require(actor.hasPermission("servercore.bypass.cooldown")||cooldowns.getOrDefault(id,0L)<=now,tr("Počkej na konec cooldownu."));require(!pending.containsKey(id),tr("Teleport už čeká."));
        int delay=actor.hasPermission("servercore.bypass.teleportdelay")?0:Math.max(0,Math.min(60,getConfig().getInt("teleport.delay-seconds",3)));
        Runnable action=()->{pending.remove(id);if(!p.isOnline())return;if(frozen.contains(id)||!safe(loc)){tell(p,tr("Teleport zrušen: cíl není bezpečný nebo hráč je zmrazen."));return;}
            Location old=p.getLocation();if(p.teleport(loc)){previous.put(id,old);int cd=Math.max(0,Math.min(3600,getConfig().getInt("teleport.cooldown-seconds",5)));cooldowns.put(id,System.currentTimeMillis()+cd*1000L);tell(p,tr("&aTeleportováno."));}else tell(p,tr("Teleport byl zrušen."));};
        if(delay==0)action.run();else{pending.put(id,Bukkit.getScheduler().runTaskLater(this,action,delay*20L));tell(p,tr("Teleport za ")+delay+tr(" s. Nehýbej se."));if(!p.equals(actor))tell(actor,tr("Teleport naplánován pro ")+p.getName());}
    }
    private void cancel(Player p){BukkitTask t=pending.remove(p.getUniqueId());if(t!=null){t.cancel();tell(p,tr("&cTeleport zrušen."));}}
    @EventHandler public void join(PlayerJoinEvent e){restore(e.getPlayer());economy.join(e.getPlayer());updateVisibility();}
    @EventHandler public void quit(PlayerQuitEvent e){Player p=e.getPlayer();UUID id=p.getUniqueId();cancel(p);if(flightUntil.remove(id)!=null||managedFlight.remove(id))naturalFlight(p);requests.remove(id);requests.values().removeIf(r->r.from().equals(id));replies.remove(id);replies.values().removeIf(id::equals);previous.remove(id);death.remove(id);god.remove(id);frozen.remove(id);vanished.remove(id);mutedPm.remove(id);blockedRequests.remove(id);}
    @EventHandler public void death(PlayerDeathEvent e){death.put(e.getEntity().getUniqueId(),e.getEntity().getLocation());cancel(e.getEntity());}
    @EventHandler public void respawn(PlayerRespawnEvent e){Bukkit.getScheduler().runTask(this,()->{Player p=e.getPlayer();if(p.isOnline()){restore(p);if(flightUntil.containsKey(p.getUniqueId()))p.setAllowFlight(true);}});}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(PlayerMoveEvent e){if(e.getTo()==null)return;Location a=e.getFrom(),b=e.getTo();boolean moved=!Objects.equals(a.getWorld(),b.getWorld())||a.getX()!=b.getX()||a.getY()!=b.getY()||a.getZ()!=b.getZ();if(moved){cancel(e.getPlayer());if(frozen.contains(e.getPlayer().getUniqueId()))e.setCancelled(true);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void freezeTeleport(PlayerTeleportEvent e){cancel(e.getPlayer());if(frozen.contains(e.getPlayer().getUniqueId()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(EntityDamageEvent e){if(e.getEntity() instanceof Player p){if(god.contains(p.getUniqueId()))e.setCancelled(true);else if(e.getFinalDamage()>0)cancel(p);}}
    @Override public List<String> onTabComplete(CommandSender s,Command command,String alias,String[] a){String c=command.getName();if(c.equals("servercore")){if(a.length==1){List<String> all=new ArrayList<>(List.of("help","version"));if(s.hasPermission("servercore.command.reload"))all.add("reload");for(String name:getDescription().getCommands().keySet())if(!name.equals(c)&&s.hasPermission("servercore.command."+name))all.add(name);return filter(all,a[0]);}PluginCommand sub=getCommand(a[0]);return sub==null||sub.getName().equals(c)?List.of():onTabComplete(s,sub,a[0],Arrays.copyOfRange(a,1,a.length));}
        if(!s.hasPermission("servercore.command."+c)||a.length==0)return List.of();if(c.equals("primlaungugage"))return a.length==1?filter(Messages.LANGUAGES,a[0]):List.of();
        if(EconomyModule.COMMANDS.contains(c))return economy.tabs(s,c,a);
        if(c.equals("kits"))return kits.tabs(s,a);
        if(c.equals("showdomain"))return a.length==1?filter(List.of("true","false"),a[0]):List.of();
        if(c.equals("priority"))return priorities.tabs(a);
        if(ItemModule.COMMANDS.contains(c))return items.tabs(s,c,a);
        if(InventoryModule.COMMANDS.contains(c))return inventories.tabs(s,c,a);
        if(c.equals("blocklog"))return blocklog.tabs(s,a);
        if(ModerationModule.COMMANDS.contains(c))return moderation.tabs(s,c,a);
        if(PlayerExtras.COMMANDS.contains(c))return playerExtras.tabs(s,c,a);
        if(WorldExtras.COMMANDS.contains(c))return worldExtras.tabs(s,c,a);
        if(ServerExtras.COMMANDS.contains(c))return serverExtras.tabs(s,c,a);
        List<String> opts=new ArrayList<>();int n=a.length;String last=a[n-1];boolean players=false;
        if(c.equals("fly")){if(n==1){opts.addAll(List.of("on","off"));players=true;}else if(n==2&&(a[0].equalsIgnoreCase("on")||a[0].equalsIgnoreCase("off")))players=true;}
        else if(Set.of("flyspeed","walkspeed","speed").contains(c)){if(n==1){opts.addAll(List.of("0","1","2","3","4","5","6","7","8","9","10","reset"));if(c.equals("speed"))opts.addAll(List.of("fly","walk"));}else if(c.equals("speed")&&n==2&&Set.of("fly","walk").contains(a[0].toLowerCase(Locale.ROOT)))opts.addAll(List.of("1","2","3","4","5","6","7","8","9","10","reset"));else if(n<=3)players=true;}
        else if(c.equals("gm")){if(n==1)opts.addAll(List.of("survival","creative","adventure","spectator"));else if(n==2)players=true;}
        else if(c.equals("tfly")){if(n==1)opts.addAll(List.of("30s","5m","1h"));else if(n==2)players=true;}
        else if(Set.of("home","delhome","renamehome").contains(c)&&n==1&&s instanceof Player p)opts.addAll(store.keys(path(p)+".homes"));
        else if(Set.of("warp","delwarp","renamewarp").contains(c)&&n==1)for(String w:store.keys("warps")){if(!c.equals("warp")||warpAllowed(s,w))opts.add(w);}
        else if(Set.of("day","night","sun","rain","storm").contains(c)&&n==1)Bukkit.getWorlds().forEach(w->opts.add(w.getName()));
        else if(c.equals("tppos")&&n==4)Bukkit.getWorlds().forEach(w->opts.add(w.getName()));
        else if(Set.of("tp","tpa","tpahere","tphere","msg","kick","heal","feed","god","ungod","ext","repair","clear","ping","pos","glow","kill","vanish","freeze","gmc","gms","gma","gmsp","spawn","enderchest").contains(c)&&n==1)players=true;
        if(players&&(s.hasPermission("servercore.command."+c+".others")||Set.of("tp","tpa","tpahere","msg","kick").contains(c)))for(Player p:Bukkit.getOnlinePlayers())if(!(s instanceof Player viewer)||viewer.canSee(p))opts.add(p.getName());
        return filter(opts,last);
    }
    private List<String> filter(Collection<String> a,String prefix){return a.stream().filter(s->s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))).distinct().sorted().toList();}
}
