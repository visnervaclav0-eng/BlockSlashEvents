package cz.servercore;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.*;
import java.io.IOException;
import java.util.*;

final class InventoryModule implements Listener {
    static final Set<String> COMMANDS=Set.of("invsee","invsave","invload","invlist","invcheck","invremove");
    private final ServerCore plugin;private final Store store;
    InventoryModule(ServerCore p)throws Exception{plugin=p;store=new Store(p.getDataFolder().toPath().resolve("inventories.yml"));}
    private void require(boolean ok,String key){if(!ok)throw new IllegalArgumentException(key);}
    private void tell(CommandSender s,String key,Object... values){String text=plugin.tr(key);for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));plugin.tell(s,text);}
    private Player player(CommandSender s){require(s instanceof Player,"Tento příkaz vyžaduje hráče.");return (Player)s;}
    private OfflinePlayer target(CommandSender s,String name){Player p=Bukkit.getPlayerExact(name);if(p!=null){require(!(s instanceof Player v)||v.canSee(p),"Hráč není online.");return p;}require(s instanceof ConsoleCommandSender||s.hasPermission("servercore.command.invsee.offline"),"eco.permission");OfflinePlayer found=null;for(OfflinePlayer off:Bukkit.getOfflinePlayers())if(name.equalsIgnoreCase(off.getName())){require(found==null,"eco.account");found=off;}require(found!=null,"eco.account");return found;}
    private boolean offlineEdit(CommandSender s){return s instanceof ConsoleCommandSender||s.hasPermission("servercore.command.invsee")&&s.hasPermission("servercore.command.invsee.edit")&&s.hasPermission("servercore.command.invsee.offline")&&s.hasPermission("servercore.command.invsee.offline.edit");}
    private boolean offlineEnabled(){return plugin.getConfig().getBoolean("inventory.offline-edits-enabled",true);}
    private String pending(UUID id){return "pending."+id;}
    private String status(UUID id){return store.data.getString(pending(id)+".status","none");}
    private String revision(UUID id){String k="offline."+id;return store.data.getString(k+".revision",Long.toString(store.data.getLong(k+".date",-1)));}
    private void mutate(Runnable action)throws IOException{
        String prior=store.data.saveToString();
        try{action.run();store.save();}catch(IOException|RuntimeException ex){try{store.data.loadFromString(prior);}catch(Exception failed){plugin.getLogger().severe("Inventory state recovery failed: "+failed);}throw ex;}
    }
    private static ItemStack copy(ItemStack i){return i==null||i.getType().isAir()?null:i.clone();}
    private static ItemStack[] copy(ItemStack[] a){return Arrays.stream(a).map(InventoryModule::copy).toArray(ItemStack[]::new);}
    private String root(UUID id){return "backups."+id;}
    private String key(UUID id,String backup){return root(id)+"."+backup;}
    private String uid(){return UUID.randomUUID().toString().substring(0,12);}
    private record Snapshot(ItemStack[] items,int level,float progress,int total){}
    private Snapshot snapshot(Player p){return new Snapshot(copy(p.getInventory().getContents()),p.getLevel(),p.getExp(),p.getTotalExperience());}
    private String save(Player p,String name,boolean auto)throws IOException {
        String path=key(p.getUniqueId(),name);require(!store.data.contains(path),"inv.exists");
        Set<String> names=store.keys(root(p.getUniqueId()));
        require(names.size()<Math.max(1,Math.min(500,plugin.getConfig().getInt("inventory.max-backups",50))),"inv.max");
        Snapshot sn=snapshot(p);store.data.set(path+".items",Arrays.asList(sn.items));store.data.set(path+".level",sn.level);store.data.set(path+".progress",sn.progress);store.data.set(path+".total",sn.total);store.data.set(path+".date",System.currentTimeMillis());store.data.set(path+".automatic",auto);
        try{store.save();}catch(IOException ex){store.data.set(path,null);throw ex;}return name;
    }
    private Snapshot read(UUID id,String name){
        return readPath(key(id,name));}
    private ItemStack[] readItems(String path){List<?> list=store.data.getList(path);require(list!=null&&list.size()<=45,"inv.missing");
        ItemStack[] items=new ItemStack[list.size()];for(int i=0;i<items.length;i++){Object o=list.get(i);require(o==null||o instanceof ItemStack,"inv.missing");items[i]=copy((ItemStack)o);}
        return items;}
    private Snapshot readPath(String path){ItemStack[] items=readItems(path+".items");
        float progress=(float)store.data.getDouble(path+".progress");int level=store.data.getInt(path+".level"),total=store.data.getInt(path+".total");
        require(level>=0&&total>=0&&Float.isFinite(progress)&&progress>=0&&progress<=1,"inv.missing");
        return new Snapshot(items,level,progress,total);
    }
    private static class View implements InventoryHolder {
        final UUID viewer,target;final ItemStack[] original;final boolean edit,offline;final String revision;Inventory inventory;ItemStack selected;
        View(UUID viewer,UUID target,ItemStack[] contents,boolean edit,boolean offline,String revision){this.viewer=viewer;this.target=target;original=copy(contents);this.edit=edit;this.offline=offline;this.revision=revision;}
        public Inventory getInventory(){return inventory;}
    }
    private ItemStack icon(Material m,String key){ItemStack i=new ItemStack(m);var meta=i.getItemMeta();meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',plugin.tr(key)));i.setItemMeta(meta);return i;}
    private void open(Player viewer,OfflinePlayer target,ItemStack[] items,boolean edit){
        open(viewer,target,items,edit,false,null);}
    private void open(Player viewer,OfflinePlayer target,ItemStack[] items,boolean edit,boolean offline,String revision){
        require(items.length<=45,"inv.missing");View v=new View(viewer.getUniqueId(),target.getUniqueId(),items,edit,offline,revision);
        v.inventory=Bukkit.createInventory(v,54,plugin.tr(edit?(offline?"inv.offline.editor":"inv.editor"):"inv.view").replace("{0}",target.getName()));
        for(int i=0;i<items.length;i++)v.inventory.setItem(i,copy(items[i]));
        if(edit){v.inventory.setItem(49,icon(Material.LIME_DYE,offline?"inv.offline.queue":"inv.apply"));v.inventory.setItem(53,icon(Material.RED_DYE,"kits.cancel"));tell(viewer,"inv.instructions");}
        viewer.openInventory(v.inventory);
    }
    void execute(CommandSender s,String c,String[] a)throws IOException{
        require(a.length>=1,"inv.usage");OfflinePlayer account=target(s,a[0]);Player p=account.getPlayer();UUID id=account.getUniqueId();
        switch(c){
            case "invsee"->{
                String op=a.length>1?a[1].toLowerCase(Locale.ROOT):"view";
                if(op.equals("pending")||op.equals("cancel")){
                    require(offlineEdit(s),"eco.permission");String k=pending(id);
                    if(op.equals("pending")){require(a.length==2,"inv.pending.usage");String st=status(id);tell(s,"inv.pending.status",account.getName(),plugin.tr("inv.status."+st),store.data.getString(k+".actor-name","-"));String reason=store.data.getString(k+".reason");if(reason!=null)tell(s,reason);String backup=store.data.getString(k+".backup");if(backup!=null)tell(s,"inv.pending.backup",backup);return;}
                    require(a.length==3&&a[2].equalsIgnoreCase("confirm"),"inv.pending.usage");require(OfflineEditRules.unresolved(status(id)),"inv.pending.none");
                    mutate(()->{store.data.set(k+".status","cancelled");store.data.set(k+".base",null);store.data.set(k+".next",null);store.data.set(k+".cancelled-by",s.getName());});
                    plugin.getLogger().info(s.getName()+" cancelled offline inventory edit for "+id);tell(s,"inv.pending.cancelled");return;
                }
                require(a.length==1||a.length==2&&op.equals("edit"),"inv.pending.usage");boolean edit=op.equals("edit");if(edit)require(s.hasPermission("servercore.command.invsee.edit"),"eco.permission");
                Player viewer=player(s);require(!edit||!viewer.getUniqueId().equals(id),"inv.self");
                if(p==null){if(edit)require(offlineEdit(s),"eco.permission");Snapshot snap=readPath("offline."+id);if(edit){require(offlineEnabled(),"extra.disabled");require(!OfflineEditRules.unresolved(status(id)),"inv.pending.exists");tell(s,"inv.offline.editnotice");open(viewer,account,snap.items,true,true,revision(id));}else{sayOffline(s);open(viewer,account,snap.items,false);}}
                else open(viewer,p,p.getInventory().getContents(),edit);
            }
            case "invsave"->{require(p!=null,"inv.offline");require(a.length<=2,"inv.usage");String name=a.length==2?Rules.name(a[1]):uid();save(p,name,false);tell(s,"inv.saved",name);}
            case "invlist"->{require(a.length==1,"inv.usage");tell(s,"inv.list",account.getName(),String.join(", ",store.keys(root(id))));}
            case "invcheck"->{require(a.length==2,"inv.usage");open(player(s),account,read(id,Rules.name(a[1])).items,false);}
            case "invload"->{require(p!=null,"inv.offline");require(a.length==3&&a[2].equalsIgnoreCase("confirm"),"inv.confirm");Snapshot sn=read(id,Rules.name(a[1]));require(sn.items.length==p.getInventory().getContents().length,"inv.missing");
                // Close any container before restoring. Do not write to a player in the middle of moving an item.
                require(p.getItemOnCursor().getType().isAir(),"inv.busy");p.closeInventory();String backup=save(p,uid(),true);p.getInventory().setContents(copy(sn.items));p.setTotalExperience(sn.total);p.setLevel(sn.level);p.setExp(sn.progress);tell(s,"inv.loaded",backup);plugin.getLogger().info(s.getName()+" restored "+p.getName()+" from "+a[1]);}
            case "invremove"->{require(a.length==3&&a[2].equalsIgnoreCase("confirm"),"inv.confirm");String path=key(id,Rules.name(a[1]));require(store.data.contains(path),"inv.missing");String prior=store.data.saveToString();store.data.set(path,null);try{store.save();}catch(IOException ex){try{store.data.loadFromString(prior);}catch(Exception failed){plugin.getLogger().severe("Inventory snapshot rollback failed: "+failed);}throw ex;}tell(s,"inv.removed");}
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof View v))return;
        boolean cancelled=e.isCancelled();e.setCancelled(true);if(cancelled||!(e.getWhoClicked() instanceof Player p)||!v.viewer.equals(p.getUniqueId())||!v.edit||!p.hasPermission("servercore.command.invsee")||!p.hasPermission("servercore.command.invsee.edit")||v.offline&&!offlineEdit(p))return;
        int raw=e.getRawSlot();if(raw<0)return;
        if(e.getClick()==ClickType.RIGHT&&raw<v.original.length){v.inventory.setItem(raw,null);return;}
        if(e.getClick()!=ClickType.LEFT)return;
        if(raw>=54){v.selected=copy(e.getCurrentItem());return;}
        if(raw<v.original.length){if(v.selected!=null)v.inventory.setItem(raw,copy(v.selected));return;}
        if(raw==49||raw==53)Bukkit.getScheduler().runTask(plugin,()->{
            if(!p.isOnline()||p.getOpenInventory().getTopInventory().getHolder()!=v||!p.hasPermission("servercore.command.invsee")||!p.hasPermission("servercore.command.invsee.edit")||v.offline&&!offlineEdit(p))return;
            if(raw==53){p.closeInventory();return;}
            Player t=Bukkit.getPlayer(v.target);
            try{
                ItemStack[] next=new ItemStack[v.original.length];for(int i=0;i<next.length;i++)next[i]=copy(v.inventory.getItem(i));
                if(v.offline){queue(p,v,next);p.closeInventory();return;}
                require(t!=null&&t.isOnline()&&p.canSee(t),"Hráč není online.");
                require(t.getItemOnCursor().getType().isAir()&&Arrays.equals(v.original,copy(t.getInventory().getContents())),"inv.changed");
                // Disallow editing when a target is interacting with a separate container.
                require(t.getOpenInventory().getTopInventory().getType()==InventoryType.CRAFTING,"inv.busy");
                save(t,uid(),true);t.getInventory().setContents(next);tell(p,"item.updated");plugin.getLogger().info(p.getName()+" edited inventory of "+t.getName());p.closeInventory();
            }catch(IllegalArgumentException ex){tell(p,ex.getMessage());}catch(IOException ex){tell(p,"inv.io");plugin.getLogger().warning("Inventory backup failed: "+ex);}
        });
    }
    private void queue(Player editor,View v,ItemStack[] next)throws IOException{
        require(offlineEnabled(),"extra.disabled");require(offlineEdit(editor),"eco.permission");require(Bukkit.getPlayer(v.target)==null,"inv.pending.online");
        require(!OfflineEditRules.unresolved(status(v.target)),"inv.pending.exists");
        Snapshot cached=readPath("offline."+v.target);
        require(Objects.equals(v.revision,revision(v.target))&&Arrays.equals(cached.items,v.original),"inv.changed");
        require(!Arrays.equals(v.original,next),"inv.pending.nochange");
        String k=pending(v.target);long now=System.currentTimeMillis();long days=Math.max(1,Math.min(30,plugin.getConfig().getLong("inventory.offline-edit-expiry-days",7)));
        mutate(()->{store.data.set(k,null);store.data.set(k+".status","queued");store.data.set(k+".actor",editor.getUniqueId().toString());store.data.set(k+".actor-name",editor.getName());store.data.set(k+".created",now);store.data.set(k+".expires",now+days*86400000L);store.data.set(k+".revision",v.revision);store.data.set(k+".base",Arrays.asList(copy(v.original)));store.data.set(k+".next",Arrays.asList(copy(next)));});
        plugin.getLogger().info(editor.getName()+" queued offline inventory edit for "+v.target);tell(editor,"inv.pending.queued");
    }
    private void conflict(UUID id,String why)throws IOException{String k=pending(id);mutate(()->{store.data.set(k+".status","conflict");store.data.set(k+".reason",why);});plugin.getLogger().warning("Pending inventory edit for "+id+" not applied: "+why);}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void loginApply(PlayerJoinEvent e){
        Player p=e.getPlayer();UUID id=p.getUniqueId();String k=pending(id);if(!offlineEnabled()||!status(id).equals("queued"))return;
        try{
            ItemStack[] base=readItems(k+".base"),next=readItems(k+".next");ItemStack[] current=copy(p.getInventory().getContents());
            String actorRaw=store.data.getString(k+".actor");require(actorRaw!=null,"inv.missing");Player actor=Bukkit.getPlayer(UUID.fromString(actorRaw));
            // An offline actor's previously approved queue is retained. If the actor is online, check current permissions again.
            boolean allowed=actor==null?!plugin.getConfig().getBoolean("inventory.offline-edit-require-online-editor",false):offlineEdit(actor);
            String why=OfflineEditRules.conflict(System.currentTimeMillis(),store.data.getLong(k+".expires"),Objects.equals(store.data.getString(k+".revision"),revision(id)),Arrays.equals(base,current)&&next.length==current.length,allowed);
            if(why==null&&(p.getOpenInventory().getTopInventory().getType()!=InventoryType.CRAFTING||!p.getItemOnCursor().getType().isAir()))why="inv.busy";
            if(why!=null){conflict(id,why);if(actor!=null)tell(actor,"inv.pending.failed",p.getName());return;}
            // Save the current inventory, then durably mark the operation as in progress BEFORE mutating playerdata.
            // If the server stops during application, never automatically replay an ambiguous write.
            String backup=save(p,uid(),true);
            mutate(()->{store.data.set(k+".status","applying");store.data.set(k+".backup",backup);});
            p.getInventory().setContents(copy(next));p.saveData();
            mutate(()->{store.data.set(k+".status","applied");store.data.set(k+".base",null);store.data.set(k+".next",null);store.data.set(k+".applied-at",System.currentTimeMillis());});
            plugin.getLogger().info("Offline inventory edit applied by "+store.data.getString(k+".actor-name","?")+" to "+id+"; backup="+backup);
            if(actor!=null)tell(actor,"inv.pending.applied",p.getName());tell(p,"inv.pending.notice");
        }catch(Exception ex){
            // Preserve applying state on ambiguous failure. If no mutation began, safely hold for review.
            if(status(id).equals("queued"))try{conflict(id,"inv.io");}catch(IOException failure){plugin.getLogger().severe("Cannot mark offline edit conflict: "+failure);}
            plugin.getLogger().warning("Offline inventory edit held for "+id+": "+ex);
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof View)e.setCancelled(true);}
    private void sayOffline(CommandSender s){tell(s,"inv.offline.snapshot");}
    @EventHandler(priority=EventPriority.MONITOR) public void logout(org.bukkit.event.player.PlayerQuitEvent e){
        if(!plugin.getConfig().getBoolean("inventory.cache-on-quit",true))return;Player p=e.getPlayer();String path="offline."+p.getUniqueId();Snapshot snap=snapshot(p);String prior=store.data.saveToString();
        store.data.set(path+".items",Arrays.asList(snap.items));store.data.set(path+".level",snap.level);store.data.set(path+".progress",snap.progress);store.data.set(path+".total",snap.total);store.data.set(path+".date",System.currentTimeMillis());store.data.set(path+".revision",UUID.randomUUID().toString());store.data.set(path+".name",p.getName());
        try{store.save();}catch(IOException ex){try{store.data.loadFromString(prior);}catch(Exception failed){plugin.getLogger().severe("Inventory cache recovery failed: "+failed);}plugin.getLogger().warning("Offline inventory cache save failed: "+ex);}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void death(PlayerDeathEvent e){
        if(!plugin.getConfig().getBoolean("inventory.backup-on-death",true))return;
        try{save(e.getEntity(),uid(),true);}catch(Exception ex){plugin.getLogger().warning("Death inventory backup failed for "+e.getEntity().getUniqueId()+": "+ex.getMessage());}
    }
    void backupBeforeClear(Player p)throws IOException {save(p,uid(),true);}
    void closeMenus(){for(Player p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof View)p.closeInventory();}
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==0)return List.of();List<String> opts=new ArrayList<>();if(a.length==1){for(Player p:Bukkit.getOnlinePlayers())if(!(s instanceof Player v)||v.canSee(p))opts.add(p.getName());if(s.hasPermission("servercore.command.invsee.offline"))for(String raw:store.keys("offline"))try{UUID u=UUID.fromString(raw);if(Bukkit.getPlayer(u)==null){String name=store.data.getString("offline."+raw+".name");if(name!=null&&name.toLowerCase(Locale.ROOT).startsWith(a[0].toLowerCase(Locale.ROOT)))opts.add(name);}}catch(IllegalArgumentException ignored){}}else if(c.equals("invsee")&&a.length==2){if(s.hasPermission("servercore.command.invsee.edit"))opts.add("edit");if(offlineEdit(s)){opts.add("pending");opts.add("cancel");}}else if(c.equals("invsee")&&a.length==3&&a[1].equalsIgnoreCase("cancel")&&offlineEdit(s))opts.add("confirm");else if(a.length==2&&Set.of("invload","invcheck","invremove").contains(c)){Player p=Bukkit.getPlayerExact(a[0]);if(p!=null&&(!(s instanceof Player v)||v.canSee(p)))opts.addAll(store.keys(root(p.getUniqueId())));}else if(a.length==3&&Set.of("invload","invremove").contains(c))opts.add("confirm");String prefix=a[a.length-1].toLowerCase(Locale.ROOT);return opts.stream().filter(t->t.toLowerCase(Locale.ROOT).startsWith(prefix)).distinct().sorted().limit(100).toList();}
}
