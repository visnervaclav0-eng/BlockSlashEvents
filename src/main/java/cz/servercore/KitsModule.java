package cz.servercore;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import java.io.IOException;
import java.util.*;
import static cz.servercore.KitRules.Rank;

final class KitsModule implements Listener {
    private static final int CAPACITY=36, SAVE=39, CANCEL=41, HELP=44;
    private static final long DEFAULT_COOLDOWN=86400L;
    private final ServerCore plugin;
    private final Store store;
    private final Map<Rank,Long> revisions=new EnumMap<>(Rank.class);

    KitsModule(ServerCore plugin) throws Exception {
        this.plugin=plugin;
        store=new Store(plugin.getDataFolder().toPath().resolve("kits.yml"));
        boolean changed=false;
        for(Rank rank:Rank.values()){
            String path=root(rank);
            if(!store.data.contains(path+".items")){
                store.data.set(path+".items",starter(rank));changed=true;
            }
            if(!store.data.contains(path+".cooldown-seconds")){
                store.data.set(path+".cooldown-seconds",DEFAULT_COOLDOWN);changed=true;
            }
            revisions.put(rank,0L);
            items(rank); // reject corrupt templates; never silently replace them
        }
        if(changed)store.save();
    }
    private String root(Rank rank){return "kits."+rank.id;}
    private String claimKey(Player p,Rank rank){return "claims."+p.getUniqueId()+"."+rank.id;}
    private List<ItemStack> starter(Rank rank){
        return switch(rank){
            case DEFAULT -> List.of(new ItemStack(Material.STONE_PICKAXE),new ItemStack(Material.BREAD,8));
            case VIP -> List.of(new ItemStack(Material.STONE_PICKAXE),new ItemStack(Material.BREAD,12),new ItemStack(Material.TORCH,16));
            case MVP -> List.of(new ItemStack(Material.IRON_PICKAXE),new ItemStack(Material.BREAD,16),new ItemStack(Material.TORCH,16));
            case DELTA -> List.of(new ItemStack(Material.IRON_PICKAXE),new ItemStack(Material.IRON_SWORD),new ItemStack(Material.BREAD,20));
            case DELTAPLUS -> List.of(new ItemStack(Material.IRON_PICKAXE),new ItemStack(Material.IRON_SWORD),new ItemStack(Material.IRON_AXE),new ItemStack(Material.BREAD,24));
        };
    }
    private static boolean empty(ItemStack item){return item==null||item.getType().isAir()||item.getAmount()<=0;}
    private static boolean valid(ItemStack item){return !empty(item)&&item.getType().isItem()&&item.getAmount()<=item.getMaxStackSize();}
    private List<ItemStack> items(Rank rank){
        List<?> source=store.data.getList(root(rank)+".items");
        if(source==null||source.size()>CAPACITY)throw new IllegalArgumentException("kits.invalid");
        List<ItemStack> out=new ArrayList<>();
        for(Object obj:source){if(!(obj instanceof ItemStack stack)||!valid(stack))throw new IllegalArgumentException("kits.invalid");out.add(stack.clone());}
        return out;
    }
    private long waitFor(Player p,Rank rank){
        return KitRules.remaining(store.data.getLong(claimKey(p,rank),0),System.currentTimeMillis(),store.data.getLong(root(rank)+".cooldown-seconds",DEFAULT_COOLDOWN));
    }
    private String msg(String key,Object... values){
        String text=plugin.tr(key);
        for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));
        return text;
    }
    private String color(String text){return ChatColor.translateAlternateColorCodes('&',text);}
    private void tell(CommandSender s,String key,Object... values){plugin.tell(s,msg(key,values));}
    private void require(boolean good,String key){if(!good)throw new IllegalArgumentException(key);}
    private boolean access(Player p,Rank rank){return p.hasPermission(rank.permission());}
    private boolean canEdit(Player p){return p.hasPermission("servercore.command.kits")&&p.hasPermission("servercore.command.kits.edit");}
    private ItemStack icon(Material type,String name,String... lines){
        ItemStack item=new ItemStack(type);ItemMeta meta=item.getItemMeta();
        meta.setDisplayName(color(name));meta.setLore(Arrays.stream(lines).map(this::color).toList());item.setItemMeta(meta);return item;
    }
    void execute(CommandSender s,String[] args)throws IOException {
        require(s instanceof Player,"Tento příkaz vyžaduje hráče.");
        Player p=(Player)s;
        if(args.length==0){openMenu(p);return;}
        if(args[0].equalsIgnoreCase("edit")){
            require(canEdit(p),"eco.permission");require(args.length==2,"kits.edit.usage");
            openEditor(p,Rank.find(args[1]));return;
        }
        require(args.length==1,"kits.usage");claim(p,Rank.find(args[0]));
    }
    List<String> tabs(CommandSender s,String[] args){
        List<String> options=new ArrayList<>();
        if(args.length==1){for(Rank rank:Rank.values())options.add(rank.label);if(s.hasPermission("servercore.command.kits.edit"))options.add("edit");}
        else if(args.length==2&&args[0].equalsIgnoreCase("edit")&&s.hasPermission("servercore.command.kits.edit"))for(Rank rank:Rank.values())options.add(rank.label);
        if(args.length==0)return List.of();
        String prefix=args[args.length-1].toLowerCase(Locale.ROOT);
        return options.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
    private static class Menu implements InventoryHolder {
        final UUID owner; Inventory inventory;
        Menu(UUID owner){this.owner=owner;}
        @Override public Inventory getInventory(){return inventory;}
    }
    private static final class Editor extends Menu {
        final Rank rank;final long revision;
        Editor(UUID owner,Rank rank,long revision){super(owner);this.rank=rank;this.revision=revision;}
    }
    private void openMenu(Player p){
        Menu menu=new Menu(p.getUniqueId());menu.inventory=Bukkit.createInventory(menu,27,color(msg("kits.title")));
        for(Rank rank:Rank.values()){
            long wait=waitFor(p,rank);boolean allowed=access(p,rank);
            String status=!allowed?msg("kits.locked"):items(rank).isEmpty()?msg("kits.empty"):wait>0?msg("kits.wait",wait):msg("kits.ready");
            menu.inventory.setItem(rank.slot,icon(Material.valueOf(rank.banner),rank.color+rank.label,msg("kits.items",items(rank).size()),status,msg("kits.click")));
        }
        p.openInventory(menu.inventory);
    }
    private void openEditor(Player p,Rank rank){
        Editor edit=new Editor(p.getUniqueId(),rank,revisions.get(rank));
        edit.inventory=Bukkit.createInventory(edit,45,color(msg("kits.editor",rank.label)));
        List<ItemStack> contents=items(rank);
        for(int i=0;i<contents.size();i++)edit.inventory.setItem(i,contents.get(i));
        edit.inventory.setItem(SAVE,icon(Material.LIME_DYE,msg("kits.save")));
        edit.inventory.setItem(CANCEL,icon(Material.RED_DYE,msg("kits.cancel")));
        edit.inventory.setItem(HELP,icon(Material.BOOK,msg("kits.instructions"),msg("kits.copy"),msg("kits.remove"),msg("kits.close")));
        p.openInventory(edit.inventory);
        tell(p,"kits.copy");tell(p,"kits.remove");tell(p,"kits.close");
    }
    private void saveEditor(Player p,Editor edit)throws IOException {
        require(canEdit(p),"eco.permission");
        require(revisions.get(edit.rank)==edit.revision,"kits.conflict");
        List<ItemStack> result=new ArrayList<>();
        for(int i=0;i<CAPACITY;i++){
            ItemStack item=edit.inventory.getItem(i);
            if(empty(item))continue;
            require(valid(item),"kits.invalid");result.add(item.clone());
        }
        String path=root(edit.rank)+".items";
        Object old=store.data.get(path);
        store.data.set(path,result);
        try{store.save();}catch(IOException ex){store.data.set(path,old);throw ex;}
        revisions.merge(edit.rank,1L,Long::sum);
        plugin.getLogger().info(p.getName()+" edited kit "+edit.rank.id+" ("+result.size()+" stacks)");
        tell(p,"kits.saved",edit.rank.label);p.closeInventory();
    }
    // Compute a complete new main inventory before changing anything.
    static ItemStack[] fit(ItemStack[] current,List<ItemStack> rewards,int inventoryLimit){
        List<ItemStack> next=KitRules.fit(Arrays.asList(current),rewards,inventoryLimit,new KitRules.StackOps<ItemStack>(){
            public boolean empty(ItemStack stack){return KitsModule.empty(stack);}
            public boolean valid(ItemStack stack){return KitsModule.valid(stack);}
            public ItemStack copy(ItemStack stack){return stack.clone();}
            public boolean similar(ItemStack a,ItemStack b){return a.isSimilar(b);}
            public int amount(ItemStack stack){return stack.getAmount();}
            public int maximum(ItemStack stack){return stack.getMaxStackSize();}
            public void amount(ItemStack stack,int quantity){stack.setAmount(quantity);}
        });
        return next==null?null:next.toArray(ItemStack[]::new);
    }
    private void claim(Player p,Rank rank)throws IOException {
        require(p.hasPermission("servercore.command.kits")&&access(p,rank),"kits.locked");
        List<ItemStack> reward=items(rank);require(!reward.isEmpty(),"kits.empty");
        long seconds=waitFor(p,rank);
        if(seconds>0){tell(p,"kits.wait",seconds);return;}
        PlayerInventory inventory=p.getInventory();
        ItemStack[] before=inventory.getStorageContents();
        ItemStack[] after=fit(before,reward,inventory.getMaxStackSize());
        require(after!=null,"kits.full");
        String key=claimKey(p,rank);Object old=store.data.get(key);
        store.data.set(key,System.currentTimeMillis());
        try{store.save();}catch(IOException ex){store.data.set(key,old);throw ex;}
        // Persist cooldown before giving items: crash cannot allow a repeated claim
        // through a missing cooldown; a crash before delivery can consume the claim.
        inventory.setStorageContents(after);
        tell(p,"kits.claimed",rank.label);
    }
    private boolean active(Player p,Menu menu){
        return p.isOnline()&&p.getOpenInventory().getTopInventory().getHolder()==menu&&menu.owner.equals(p.getUniqueId());
    }
    private void safeAction(Player p,Runnable action){
        try{action.run();}catch(IllegalArgumentException ex){tell(p,ex.getMessage());}
        catch(java.io.UncheckedIOException ex){plugin.getLogger().warning("Kits save: "+ex);tell(p,"kits.io");}
        catch(RuntimeException ex){plugin.getLogger().warning("Kits action: "+ex);tell(p,"kits.io");}
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof Menu menu))return;
        boolean cancelled=e.isCancelled();e.setCancelled(true);
        if(cancelled||!(e.getWhoClicked() instanceof Player p)||!menu.owner.equals(p.getUniqueId())||!p.hasPermission("servercore.command.kits"))return;
        int raw=e.getRawSlot();
        if(raw<0 || (e.getClick()!=ClickType.LEFT&&e.getClick()!=ClickType.RIGHT))return;
        if(menu instanceof Editor edit){
            if(!canEdit(p))return;
            if(raw<CAPACITY&&e.getClick()==ClickType.RIGHT){edit.inventory.setItem(raw,null);return;}
            if(e.getClick()!=ClickType.LEFT)return;
            if(raw>=edit.inventory.getSize()){
                ItemStack original=e.getCurrentItem();
                if(empty(original))return;
                if(!valid(original)){tell(p,"kits.invalid");return;}
                for(int i=0;i<CAPACITY;i++)if(empty(edit.inventory.getItem(i))){edit.inventory.setItem(i,original.clone());return;}
                tell(p,"kits.editor.full");return;
            }
            if(raw==SAVE||raw==CANCEL)Bukkit.getScheduler().runTask(plugin,()->{
                if(!active(p,edit)||!canEdit(p))return;
                if(raw==CANCEL){p.closeInventory();return;}
                safeAction(p,()->{try{saveEditor(p,edit);}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
            });
            return;
        }
        if(e.getClick()!=ClickType.LEFT)return;
        for(Rank rank:Rank.values())if(rank.slot==raw){
            Bukkit.getScheduler().runTask(plugin,()->{
                if(!active(p,menu))return;
                safeAction(p,()->{if(!p.hasPermission("servercore.command.kits"))return;p.closeInventory();try{claim(p,rank);}catch(IOException ex){throw new java.io.UncheckedIOException(ex);}});
            });return;
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void drag(InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof Menu)e.setCancelled(true);
    }
    void closeMenus(){for(Player p:Bukkit.getOnlinePlayers())if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu)p.closeInventory();}
}
