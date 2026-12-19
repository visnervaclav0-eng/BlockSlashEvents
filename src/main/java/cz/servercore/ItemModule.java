package cz.servercore;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;

final class ItemModule implements Listener {
    static final Set<String> COMMANDS=Set.of("item","give","giveall","itemname","itemlore","iteminfo","enchant","unenchant","unbreakable","durability","more","head","itemcmdata","hideflags","anvil","grindstone","stonecutter","smithingtable","enchantingtable");
    private static final String CUSTOM_LORE="§r§7ServerCore ";
    private static final Set<String> EXTENDED=Set.of("sharpness","smite","bane_of_arthropods","power");
    private static final Set<String> UNDEAD=Set.of("ZOMBIE","ZOMBIE_VILLAGER","HUSK","DROWNED","SKELETON","STRAY","BOGGED","WITHER_SKELETON","WITHER","PHANTOM","ZOMBIFIED_PIGLIN","SKELETON_HORSE","ZOMBIE_HORSE","ZOGLIN");
    private static final Set<String> ARTHROPODS=Set.of("SPIDER","CAVE_SPIDER","BEE","SILVERFISH","ENDERMITE");
    private final ServerCore plugin;
    private final NamespacedKey projectilePower;
    ItemModule(ServerCore p){plugin=p;projectilePower=new NamespacedKey(p,"projectile_power_extended");}
    private void require(boolean ok,String key){if(!ok)throw new IllegalArgumentException(key);}
    private void tell(CommandSender s,String key,Object... values){String text=plugin.tr(key);for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));plugin.tell(s,text);}
    private Player player(CommandSender s){require(s instanceof Player,"Tento příkaz vyžaduje hráče.");return (Player)s;}
    private Player target(CommandSender s,String name){Player p=Bukkit.getPlayerExact(name);require(p!=null&&(!(s instanceof Player v)||v.canSee(p)),"Hráč není online.");return p;}
    private String text(String[] a,int i){return ChatColor.translateAlternateColorCodes('&',String.join(" ",Arrays.copyOfRange(a,i,a.length)));}
    private int number(String s,int min,int max){int n=Integer.parseInt(s);require(n>=min&&n<=max,"item.range");return n;}
    private boolean toggle(String raw){require(raw.equalsIgnoreCase("true")||raw.equalsIgnoreCase("false"),"item.toggle.usage");return Boolean.parseBoolean(raw);}
    private Material material(String s){Material m=Material.matchMaterial(s);require(m!=null&&m.isItem()&&!m.isAir()&&!m.isLegacy(),"eco.material");return m;}
    private Enchantment enchant(String s){NamespacedKey k=NamespacedKey.fromString(s.toLowerCase(Locale.ROOT));Enchantment e=k==null?null:Registry.ENCHANTMENT.get(k);require(e!=null,"item.enchant.unknown");return e;}
    private String custom(Enchantment e){String name=e.getKey().getKey();return e.getKey().getNamespace().equals("minecraft")&&EXTENDED.contains(name)?name:null;}
    private String lorePrefix(String name){return CUSTOM_LORE+Character.toUpperCase(name.charAt(0))+name.substring(1).replace('_',' ')+" ";}
    private NamespacedKey customKey(String name){return new NamespacedKey(plugin,name+"_extended");}
    private boolean customLore(String line){return EXTENDED.stream().anyMatch(x->line.startsWith(lorePrefix(x)));}
    private boolean supported(String name,Material type){if(name==null)return false;if(name.equals("power"))return type==Material.BOW;return type.name().endsWith("_SWORD")||type.name().endsWith("_AXE");}
    private boolean empty(ItemStack i){return i==null||i.getType().isAir();}
    private ItemStack hand(Player p){ItemStack i=p.getInventory().getItemInMainHand();require(!empty(i),"item.hand");return i.clone();}
    private void give(Player p,ItemStack item,int amount){
        List<ItemStack> stacks=new ArrayList<>();int max=item.getMaxStackSize();
        for(int remaining=amount;remaining>0;){int n=Math.min(remaining,max);ItemStack copy=item.clone();copy.setAmount(n);stacks.add(copy);remaining-=n;}
        var inv=p.getInventory();ItemStack[] result=KitsModule.fit(inv.getStorageContents(),stacks,inv.getMaxStackSize());
        require(result!=null,"kits.full");inv.setStorageContents(result);
    }
    private void fixCustomLore(ItemMeta m,String name,Integer level){
        List<String> lore=m.hasLore()?new ArrayList<>(Objects.requireNonNull(m.getLore())):new ArrayList<>();
        lore.removeIf(s->s.startsWith(lorePrefix(name)));if(level!=null)lore.add(lorePrefix(name)+level);
        m.setLore(lore.isEmpty()?null:lore);if(level==null)m.getPersistentDataContainer().remove(customKey(name));else m.getPersistentDataContainer().set(customKey(name),PersistentDataType.INTEGER,level);
    }
    private int extended(ItemMeta meta,String name){Integer n=meta.getPersistentDataContainer().get(customKey(name),PersistentDataType.INTEGER);return n==null?0:n;}
    private double effective(ItemStack i,String name,double scale){Enchantment enchant=Registry.ENCHANTMENT.get(NamespacedKey.minecraft(name));if(enchant==null||!i.hasItemMeta())return 0;return EnchantRules.extraDamage(extended(i.getItemMeta(),name),i.getEnchantmentLevel(enchant),scale);}
    void execute(CommandSender s,String c,String[] a){
        if(Set.of("item","give","giveall").contains(c)){
            int base=c.equals("give")?1:0;require(a.length>=base+1&&a.length<=base+2,"item.give.usage");
            Material m=material(a[base]);int amount=a.length==base+2?number(a[base+1],1,2304):1;
            if(c.equals("giveall")){int ok=0,skipped=0;for(Player p:Bukkit.getOnlinePlayers()){if(s instanceof Player v&&!v.canSee(p))continue;try{give(p,new ItemStack(m),amount);ok++;}catch(IllegalArgumentException ex){skipped++;}}tell(s,"item.giveall",ok,skipped);}
            else{Player p=c.equals("give")?target(s,a[0]):player(s);give(p,new ItemStack(m),amount);tell(s,"item.given",amount,m.name(),p.getName());}
            plugin.getLogger().info(s.getName()+" /"+c+" "+String.join(" ",a));return;
        }
        Player p=player(s);
        if(Set.of("anvil","grindstone","stonecutter","smithingtable","enchantingtable").contains(c)){
            require(a.length==0,"item.station.usage");
            if(c.equals("enchantingtable")){require(p.openEnchanting(null,true)!=null,"item.station.unsupported");return;}
            String method=switch(c){case "anvil"->"openAnvil";case "grindstone"->"openGrindstone";case "stonecutter"->"openStonecutter";default->"openSmithingTable";};
            try{Object view=p.getClass().getMethod(method,Location.class,boolean.class).invoke(p,null,true);require(view!=null,"item.station.unsupported");}
            catch(ReflectiveOperationException ex){throw new IllegalArgumentException("item.station.unsupported");}return;
        }
        if(c.equals("head")){
            require(a.length<=1,"item.head.usage");OfflinePlayer owner=p;
            if(a.length==1){owner=Bukkit.getPlayerExact(a[0]);if(owner==null)for(OfflinePlayer off:Bukkit.getOfflinePlayers())if(a[0].equalsIgnoreCase(off.getName())){owner=off;break;}require(owner!=null,"eco.account");if(owner.isOnline()&&!p.canSee(Objects.requireNonNull(owner.getPlayer())))throw new IllegalArgumentException("eco.account");}
            ItemStack skull=new ItemStack(Material.PLAYER_HEAD);SkullMeta meta=(SkullMeta)skull.getItemMeta();meta.setOwningPlayer(owner);skull.setItemMeta(meta);give(p,skull,1);tell(s,"item.given",1,"PLAYER_HEAD",p.getName());return;
        }
        ItemStack item=hand(p);ItemMeta meta=item.getItemMeta();require(meta!=null,"item.hand");
        switch(c){
            case "iteminfo"->{require(a.length==0,"item.hand.usage");tell(s,"item.info",item.getType().getKey(),item.getAmount(),item.getMaxStackSize());for(var e:item.getEnchantments().entrySet())plugin.tell(s,"&7"+e.getKey().getKey()+": &b"+e.getValue());if(meta instanceof EnchantmentStorageMeta book)for(var e:book.getStoredEnchants().entrySet())plugin.tell(s,"&7"+e.getKey().getKey()+": &b"+e.getValue());for(String name:new TreeSet<>(EXTENDED))if(extended(meta,name)>255)tell(s,"item.extended.info",name,extended(meta,name));return;}
            case "itemname"->{require(a.length>=1,"item.name.usage");String value=text(a,0);require(value.length()<=256,"item.range");meta.setDisplayName(a.length==1&&a[0].equalsIgnoreCase("clear")?null:value);}
            case "itemlore"->{require(a.length>=1,"item.lore.usage");List<String> lore=meta.hasLore()?new ArrayList<>(Objects.requireNonNull(meta.getLore())):new ArrayList<>();lore.removeIf(this::customLore);if(a.length==1&&a[0].equalsIgnoreCase("clear"))lore.clear();else{require(a.length>=2,"item.lore.usage");int line=number(a[0],1,32)-1;String value=text(a,1);require(value.length()<=256&&!customLore(value),"item.range");while(lore.size()<=line)lore.add("");lore.set(line,value);}meta.setLore(lore);for(String name:new TreeSet<>(EXTENDED))if(extended(meta,name)>255)fixCustomLore(meta,name,extended(meta,name));}
            case "enchant","unenchant"->{require(a.length==(c.equals("enchant")?2:1),"item.enchant.usage");Enchantment e=enchant(a[0]);boolean book=meta instanceof EnchantmentStorageMeta;String custom=custom(e);
                if(c.equals("unenchant")){if(book)((EnchantmentStorageMeta)meta).removeStoredEnchant(e);else meta.removeEnchant(e);if(custom!=null)fixCustomLore(meta,custom,null);}
                else{int n=number(a[1],1,EnchantRules.EXTENDED_MAX);boolean extra=n>EnchantRules.VANILLA_MAX;
                    if(extra){require(!book&&supported(custom,item.getType()),"item.extended.cap");require(s.hasPermission("servercore.command.enchant.extended"),"eco.permission");}
                    else if(n>e.getMaxLevel()||!e.canEnchantItem(item)||meta.hasConflictingEnchant(e))require(s.hasPermission("servercore.command.enchant.unsafe"),"eco.permission");
                    if(book)((EnchantmentStorageMeta)meta).addStoredEnchant(e,n,true);else meta.addEnchant(e,Math.min(n,255),true);
                    if(custom!=null)fixCustomLore(meta,custom,extra?n:null);
                    if(extra)tell(s,"item.extended.info",custom,n);
                }}
            case "unbreakable"->{require(a.length<=1,"item.toggle.usage");boolean value=a.length==0?!meta.isUnbreakable():toggle(a[0]);meta.setUnbreakable(value);}
            case "durability"->{require(a.length==1&&meta instanceof Damageable&&item.getType().getMaxDurability()>0,"item.durability.usage");int max=item.getType().getMaxDurability();int remaining=number(a[0],1,max);((Damageable)meta).setDamage(max-remaining);}
            case "more"->{require(a.length<=1,"item.more.usage");item.setAmount(a.length==0?item.getMaxStackSize():number(a[0],1,item.getMaxStackSize()));}
            case "itemcmdata"->{require(a.length==1,"item.model.usage");meta.setCustomModelData(a[0].equalsIgnoreCase("clear")?null:number(a[0],0,Integer.MAX_VALUE));}
            case "hideflags"->{require(a.length<=1,"item.toggle.usage");boolean hide=a.length==0?meta.getItemFlags().isEmpty():toggle(a[0]);if(hide)meta.addItemFlags(ItemFlag.values());else meta.removeItemFlags(ItemFlag.values());}
            default->throw new IllegalArgumentException("item.hand.usage");
        }
        require(item.setItemMeta(meta),"item.hand");p.getInventory().setItemInMainHand(item);tell(s,"item.updated");plugin.getLogger().info(s.getName()+" /"+c+" "+String.join(" ",a));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void shoot(EntityShootBowEvent e){if(!(e.getEntity() instanceof Player)||e.getBow()==null||e.getBow().getType()!=Material.BOW||!(e.getProjectile() instanceof org.bukkit.entity.AbstractArrow arrow))return;double bonus=effective(e.getBow(),"power",0.5);if(bonus>0)arrow.getPersistentDataContainer().set(projectilePower,PersistentDataType.DOUBLE,bonus);}
    @EventHandler(priority=EventPriority.NORMAL,ignoreCancelled=true)
    public void extendedDamage(EntityDamageByEntityEvent e){
        if(e.getDamage()<=0)return;double bonus=0;
        if(e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK&&e.getDamager() instanceof Player p){
            ItemStack i=p.getInventory().getItemInMainHand();if(empty(i)||!i.hasItemMeta()||!supported("sharpness",i.getType()))return;
            bonus=effective(i,"sharpness",0.5);String type=e.getEntityType().name();if(UNDEAD.contains(type))bonus+=effective(i,"smite",2.5);if(ARTHROPODS.contains(type))bonus+=effective(i,"bane_of_arthropods",2.5);
        }else if(e.getCause()==EntityDamageEvent.DamageCause.PROJECTILE&&e.getDamager() instanceof org.bukkit.entity.AbstractArrow arrow){
            Double value=arrow.getPersistentDataContainer().get(projectilePower,PersistentDataType.DOUBLE);if(value!=null&&Double.isFinite(value)&&value>0&&value<=EnchantRules.EXTENDED_MAX)bonus=value;
        }
        if(bonus>0)e.setDamage(e.getDamage()+bonus);
    }
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==0)return List.of();List<String> opts=new ArrayList<>();int n=a.length;
        if(c.equals("give")&&n==1||c.equals("head")&&n==1){for(Player p:Bukkit.getOnlinePlayers())if(!(s instanceof Player v)||v.canSee(p))opts.add(p.getName());}
        else if(Set.of("item","giveall").contains(c)&&n==1||c.equals("give")&&n==2){for(Material m:Material.values())if(m.isItem()&&!m.isAir()&&!m.isLegacy())opts.add(m.name().toLowerCase(Locale.ROOT));}
        else if(Set.of("enchant","unenchant").contains(c)&&n==1){for(Enchantment e:Registry.ENCHANTMENT)opts.add(e.getKey().getNamespace().equals("minecraft")?e.getKey().getKey():e.getKey().toString());}
        else if(c.equals("enchant")&&n==2)opts.addAll(List.of("1","5","10","100","255","1000"));
        else if(Set.of("unbreakable","hideflags").contains(c)&&n==1)opts.addAll(List.of("true","false"));
        String prefix=a[n-1].toLowerCase(Locale.ROOT);return opts.stream().filter(t->t.toLowerCase(Locale.ROOT).startsWith(prefix)).distinct().sorted().limit(100).toList();}
}
