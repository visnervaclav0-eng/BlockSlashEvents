package cz.servercore;

import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import java.io.IOException;
import java.util.*;

final class PriorityModule implements Listener {
    private static final String CONFIG="commands.priorities";
    private final ServerCore plugin;
    private volatile Map<String,String> priorities=Map.of();
    // Read-only access: Spigot 1.21.1 does not expose Server#getCommandMap in its
    // API, whereas CraftServer and Paper expose this public method at runtime.
    private final CommandMap commandMap;
    PriorityModule(ServerCore plugin){
        this.plugin=plugin;
        CommandMap found=null;
        try{
            Object value=plugin.getServer().getClass().getMethod("getCommandMap").invoke(plugin.getServer());
            if(value instanceof CommandMap map)found=map;
        }catch(ReflectiveOperationException|RuntimeException ex){
            plugin.getLogger().warning("Priority: command map unavailable; only PluginCommand targets can be validated.");
        }
        commandMap=found;reload();
    }
    void reload(){
        Map<String,String> next=new LinkedHashMap<>();
        ConfigurationSection section=plugin.getConfig().getConfigurationSection(CONFIG);
        if(section!=null)for(String key:section.getKeys(false)){
            Object value=section.get(key);
            if(!(value instanceof String text))throw new IllegalArgumentException("priority.label");
            String root=PriorityRules.source(key), target=PriorityRules.target(text);
            if(next.putIfAbsent(root,target)!=null)throw new IllegalArgumentException("priority.duplicate");
        }
        else if(plugin.getConfig().contains(CONFIG)){
            Object value=plugin.getConfig().get(CONFIG);
            if(!(value instanceof Map<?,?> map&&map.isEmpty()))throw new IllegalArgumentException("priority.label");
        }
        priorities=Map.copyOf(next);
    }
    private Command command(String target){
        return commandMap==null?Bukkit.getPluginCommand(target):commandMap.getCommand(target);
    }
    private boolean available(String target){
        Command c=command(target);
        if(c==null)return false;
        if(c instanceof PluginCommand pc&&!pc.getPlugin().isEnabled())return false;
        String namespace=target.substring(0,target.indexOf(':'));
        for(Plugin p:Bukkit.getPluginManager().getPlugins())
            if(p.getName().equalsIgnoreCase(namespace)&&!p.isEnabled())return false;
        return true;
    }
    private void tell(CommandSender s,String key,Object... values){
        String text=plugin.tr(key);
        for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));
        plugin.tell(s,text);
    }
    private void writeConfig(Map<String,String> values){
        plugin.getConfig().set(CONFIG,null);
        plugin.getConfig().createSection(CONFIG,values);
    }
    private void persist(Map<String,String> next)throws IOException {
        Map<String,String> before=priorities;
        writeConfig(next);
        try{plugin.saveSettings();}catch(IOException ex){writeConfig(before);throw ex;}
        priorities=Map.copyOf(next);
    }
    void execute(CommandSender sender,String[] args)throws IOException {
        if(args.length==0||(args.length==1&&args[0].equalsIgnoreCase("list"))){
            if(priorities.isEmpty()){tell(sender,"priority.empty");return;}
            tell(sender,"priority.list");
            new TreeMap<>(priorities).forEach((root,to)->tell(sender,"priority.mapping",root,to));
            return;
        }
        if(args.length<2)throw new IllegalArgumentException("priority.usage");
        Map<String,String> next=new LinkedHashMap<>(priorities);
        if(args[0].equalsIgnoreCase("reset")){
            if(args.length==2&&args[1].equalsIgnoreCase("all"))next.clear();
            else for(String root:PriorityRules.resetSources(Arrays.copyOfRange(args,1,args.length)))next.remove(root);
            persist(next);tell(sender,"priority.reset");
            plugin.getLogger().info(sender.getName()+" reset command priorities: "+String.join(" ",Arrays.copyOfRange(args,1,args.length)));
            return;
        }
        Map<String,String> requested=PriorityRules.mappings(args[0],Arrays.copyOfRange(args,1,args.length));
        // Validate every target before changing any rule, including vanilla names.
        for(String to:requested.values())if(!available(to)){tell(sender,"priority.missing",to);return;}
        next.putAll(requested);persist(next);
        for(var e:requested.entrySet())tell(sender,"priority.mapping",e.getKey(),e.getValue());
        tell(sender,"priority.saved");
        plugin.getLogger().info(sender.getName()+" set command priorities "+requested);
    }
    List<String> tabs(String[] args){
        if(args.length==0)return List.of();
        Set<String> options=new TreeSet<>();
        if(args.length==1){
            options.addAll(List.of("list","reset","minecraft","bukkit","spigot"));
            for(Plugin p:Bukkit.getPluginManager().getPlugins())if(p.isEnabled())options.add(p.getName().toLowerCase(Locale.ROOT));
        }else if(args[0].equalsIgnoreCase("reset")){
            options.add("all");options.addAll(priorities.keySet());
        }else if(!args[0].equalsIgnoreCase("list")){
            String namespace;
            try{namespace=PriorityRules.label(args[0]);}catch(IllegalArgumentException ex){return List.of();}
            options.addAll(List.of("ban","ban-ip","banip","kick","mute","tp","give","gamemode","home","fly","help"));
            for(Plugin p:Bukkit.getPluginManager().getPlugins())if(p.getName().equalsIgnoreCase(namespace)){
                var commands=p.getDescription().getCommands();
                if(commands!=null)options.addAll(commands.keySet());
            }
            options.removeIf(name->!available(namespace+":"+name));
        }
        String prefix=args[args.length-1].toLowerCase(Locale.ROOT);
        return options.stream().filter(name->name.startsWith(prefix)).limit(100).toList();
    }
    // Rewrite the input label rather than dispatching a new elevated command.
    // The original sender and all arguments are retained, and normal target
    // execution performs its own permission checks.
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void playerCommand(PlayerCommandPreprocessEvent event){
        PriorityRules.Route route=PriorityRules.route(event.getMessage(),priorities);
        if(route==null)return;
        if(!available(route.target())){
            event.setCancelled(true);tell(event.getPlayer(),"priority.unavailable",route.target());return;
        }
        event.setMessage(route.rewritten());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void consoleCommand(ServerCommandEvent event){
        CommandSender sender=event.getSender();
        if(!(sender instanceof ConsoleCommandSender)&&!(sender instanceof RemoteConsoleCommandSender))return;
        PriorityRules.Route route=PriorityRules.route(event.getCommand(),priorities);
        if(route==null)return;
        if(!available(route.target())){
            event.setCancelled(true);tell(sender,"priority.unavailable",route.target());return;
        }
        event.setCommand(route.rewritten());
    }
}
