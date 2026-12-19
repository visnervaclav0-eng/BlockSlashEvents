package cz.servercore;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.Listener;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import java.io.IOException;
import java.util.*;

final class EconomyModule implements Listener {
    static final Set<String> COMMANDS=Set.of("balance","baltop","pay","paytoggle","eco","money","worth","setworth","sell","transactions","sellgui","worthlist");
    private final ServerCore plugin;
    final Ledger ledger;
    EconomyModule(ServerCore p) throws IOException {
        plugin=p;String storage=p.getConfig().getString("economy.storage","file").toLowerCase(Locale.ROOT);
        SqlLedger sql=switch(storage){
            case "file"->null;
            case "sqlite"->new SqlLedger("jdbc:sqlite:"+p.getDataFolder().toPath().resolve("economy.db").toAbsolutePath(),null,null,false);
            case "mysql"->{String url=p.getConfig().getString("economy.mysql.url","");if(!url.startsWith("jdbc:mysql://"))throw new IOException("Invalid MySQL JDBC URL");yield new SqlLedger(url,p.getConfig().getString("economy.mysql.user",""),p.getConfig().getString("economy.mysql.password",""),true);}
            default->throw new IOException("Unknown economy storage; expected file/sqlite/mysql");
        };
        ledger=new Ledger(p.getDataFolder().toPath().resolve("economy.properties"),Ledger.parse(p.getConfig().getString("economy.starting-balance","100.00")),sql);
    }
    String t(String key){return plugin.tr(key);}
    String format(long amount){return Ledger.decimal(amount)+" "+plugin.getConfig().getString("economy.currency-symbol","$");}
    String unit(boolean plural){return plugin.getConfig().getString(plural?"economy.currency-plural":"economy.currency-singular",plural?"coins":"coin");}
    void tell(CommandSender s,String key,Object... values){String text=t(key);for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));plugin.tell(s,text);}
    private void require(boolean ok,String key){if(!ok)throw new IllegalArgumentException(key);}
    private void permission(CommandSender s,String node){require(s.hasPermission(node),"eco.permission");}
    private Player player(CommandSender s){require(s instanceof Player,"Tento příkaz vyžaduje hráče.");return (Player)s;}
    private void args(boolean ok,String usage){if(!ok)throw new IllegalArgumentException(usage);}
    void join(Player p){try{ledger.register(p.getUniqueId(),p.getName());}catch(Exception e){plugin.getLogger().severe("Economy account creation failed: "+e);}}
    private UUID account(Player p) throws IOException {ledger.register(p.getUniqueId(),p.getName());return p.getUniqueId();}
    private UUID resolve(CommandSender s,String name) throws IOException {
        Player p=Bukkit.getPlayerExact(name);if(p!=null){if(s instanceof Player viewer&&!viewer.canSee(p))throw new IllegalArgumentException("eco.account");return account(p);}
        // Prefer the current server identity over a stale saved name.
        OfflinePlayer found=null;for(OfflinePlayer off:Bukkit.getOfflinePlayers())if(off.getName()!=null&&off.getName().equalsIgnoreCase(name)&&off.hasPlayedBefore()){if(found!=null&&!found.getUniqueId().equals(off.getUniqueId()))throw new IllegalArgumentException("eco.account");found=off;}
        if(found!=null){ledger.register(found.getUniqueId(),found.getName());return found.getUniqueId();}
        throw new IllegalArgumentException("eco.account");
    }
    private long positive(String raw){long n=Ledger.parse(raw);require(n>0,"eco.amount");return n;}
    void execute(CommandSender s,String c,String[] a) throws IOException {
        switch(c){
            case "balance"->{args(a.length<=1,"eco.balance.usage");UUID id;if(a.length==0)id=account(player(s));else{permission(s,"servercore.command.balance.others");id=resolve(s,a[0]);}tell(s,"eco.balance",ledger.name(id),format(ledger.balance(id)));}
            case "money"->{if(a.length==0){permission(s,"servercore.command.balance");execute(s,"balance",a);}else{permission(s,"servercore.command.eco");execute(s,"eco",a);}}
            case "baltop"->{args(a.length<=1,"eco.top.usage");int page=a.length==0?1:Integer.parseInt(a[0]);require(page>=1&&page<=100000,"eco.page");List<UUID> ids=new ArrayList<>(ledger.accounts());ids.removeIf(id->{Player p=Bukkit.getPlayer(id);return p!=null&&s instanceof Player viewer&&!viewer.canSee(p);});ids.sort(Comparator.comparingLong(ledger::balance).reversed().thenComparing(ledger::name));int start=(page-1)*10;require(page==1||start<ids.size(),"eco.page");tell(s,"eco.top",page);for(int i=start;i<Math.min(start+10,ids.size());i++){UUID id=ids.get(i);plugin.tell(s,"&b"+(i+1)+". &f"+ledger.name(id)+": &a"+format(ledger.balance(id)));}}
            case "pay"->{args(a.length==2,"eco.pay.usage");UUID from=account(player(s)),to=resolve(s,a[0]);long n=positive(a[1]);int bps=Math.max(0,Math.min(10000,plugin.getConfig().getInt("economy.pay-tax-basis-points",0)));long fee=(n*bps+9999)/10000;ledger.transfer(from,to,n,fee,s.getName());tell(s,"eco.sent",format(n),ledger.name(to),format(fee));Player p=Bukkit.getPlayer(to);if(p!=null)tell(p,"eco.received",format(n),ledger.name(from));}
            case "paytoggle"->{args(a.length==0,"eco.toggle.usage");UUID id=account(player(s));ledger.toggle(id);tell(s,ledger.accepts(id)?"eco.accept.on":"eco.accept.off");}
            case "eco"->{args(a.length>=2&&a.length<=3,"eco.admin.usage");String op=a[0].toLowerCase(Locale.ROOT);require(Set.of("give","take","set","reset").contains(op),"eco.admin.usage");permission(s,"servercore.command.eco."+op);args(a.length==(op.equals("reset")?2:3),"eco.admin.usage");UUID id=resolve(s,a[1]);long n=op.equals("reset")?0:Ledger.parse(a[2]);if(op.equals("give")||op.equals("take"))require(n>0,"eco.amount");long result=ledger.change(id,op,n,s.getName());tell(s,"eco.balance",ledger.name(id),format(result));}
            case "worth"->{args(a.length<=1,"eco.worth.usage");Material m=a.length==0?player(s).getInventory().getItemInMainHand().getType():material(a[0]);long n=price(m);tell(s,"eco.worth",m.name(),format(n));}
            case "setworth"->{args(a.length==2,"eco.setworth.usage");Material m=material(a[0]);long n=Ledger.parse(a[1]);String key="economy.worth."+m.name();Object old=plugin.getConfig().get(key);plugin.getConfig().set(key,Ledger.decimal(n));try{plugin.saveSettings();}catch(IOException ex){plugin.getConfig().set(key,old);throw ex;}tell(s,"eco.worth",m.name(),format(n));}
            case "worthlist"->{args(a.length<=1,"eco.worthlist.usage");int page=a.length==0?1:Integer.parseInt(a[0]);require(page>=1&&page<=100000,"eco.page");var section=plugin.getConfig().getConfigurationSection("economy.worth");List<String> keys=section==null?List.of():section.getKeys(false).stream().sorted().toList();int start=(page-1)*10;require(page==1||start<keys.size(),"eco.page");tell(s,"eco.worthlist",page);for(int i=start;i<Math.min(start+10,keys.size());i++){Material m=Material.matchMaterial(keys.get(i));if(m!=null&&m.isItem()&&!m.isAir())tell(s,"eco.worth",m.name(),format(price(m)));}}
            case "sellgui"->{args(a.length==0,"eco.sellgui.usage");permission(s,"servercore.command.sell");Player p=player(s);SellMenu menu=new SellMenu(p.getUniqueId());menu.inventory=Bukkit.createInventory(menu,27,t("eco.gui.title"));menu.inventory.setItem(11,button(Material.GOLD_INGOT,"eco.gui.hand"));if(s.hasPermission("servercore.command.sell.all"))menu.inventory.setItem(15,button(Material.CHEST,"eco.gui.all"));p.openInventory(menu.inventory);}
            case "sell"->{args(a.length==1,"eco.sell.usage");Player p=player(s);UUID id=account(p);boolean all=a[0].equalsIgnoreCase("all"), hand=a[0].equalsIgnoreCase("hand");Material selected=all||hand?null:material(a[0]);if(all)permission(s,"servercore.command.sell.all");ItemStack[] old=p.getInventory().getStorageContents(),next=old.clone();long total=0;int count=0;
                for(int i=0;i<old.length;i++){ItemStack item=old[i];if(item==null||item.getType().isAir()||item.hasItemMeta()||(hand&&i!=p.getInventory().getHeldItemSlot())||(!all&&!hand&&item.getType()!=selected))continue;long value=price(item.getType());if(value<=0)continue;total=Math.addExact(total,Math.multiplyExact(value,item.getAmount()));require(total<=Ledger.MAX,"eco.cap");count+=item.getAmount();next[i]=null;}
                require(count>0,"eco.nosale");p.getInventory().setStorageContents(next);try{ledger.change(id,"sell",total,s.getName());}catch(IOException|RuntimeException ex){p.getInventory().setStorageContents(old);throw ex;}tell(s,"eco.sold",count,format(total));}
            case "transactions"->{args(a.length<=1,"eco.history.usage");UUID id;if(a.length==0)id=account(player(s));else{permission(s,"servercore.command.transactions.others");id=resolve(s,a[0]);}tell(s,"eco.history",ledger.name(id));for(String row:ledger.history(id,10))plugin.tell(s,"&7"+row);}
        }
    }
    private static final class SellMenu implements InventoryHolder {
        final UUID owner; Inventory inventory;
        SellMenu(UUID owner){this.owner=owner;}
        @Override public Inventory getInventory(){return inventory;}
    }
    private ItemStack button(Material m,String key){ItemStack item=new ItemStack(m);var meta=item.getItemMeta();meta.setDisplayName(ChatColor.translateAlternateColorCodes('&',t(key)));item.setItemMeta(meta);return item;}
    @EventHandler(priority=EventPriority.HIGHEST) public void menuClick(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof SellMenu menu))return;
        boolean wasCancelled=e.isCancelled();e.setCancelled(true);
        if(wasCancelled||!(e.getWhoClicked() instanceof Player p)||!menu.owner.equals(p.getUniqueId())||!e.isLeftClick()||e.isShiftClick()||!p.hasPermission("servercore.command.sellgui")||!p.hasPermission("servercore.command.sell"))return;
        String mode=e.getRawSlot()==11?"hand":e.getRawSlot()==15&&p.hasPermission("servercore.command.sell.all")?"all":null;
        if(mode==null||e.getCurrentItem()==null)return;
        // Inventory close and inventory modifications must be deferred out of the click callback.
        Bukkit.getScheduler().runTask(plugin,()->{if(!p.isOnline()||p.getOpenInventory().getTopInventory().getHolder()!=menu)return;p.closeInventory();if(p.hasPermission("servercore.command.sellgui")&&p.hasPermission("servercore.command.sell"))p.performCommand("servercore:sell "+mode);});
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void menuDrag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof SellMenu)e.setCancelled(true);}
    private Material material(String raw){Material m=Material.matchMaterial(raw);require(m!=null&&!m.isAir()&&m.isItem(),"eco.material");return m;}
    private long price(Material m){String raw=plugin.getConfig().getString("economy.worth."+m.name(),"0");return Ledger.parse(raw);}
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==0)return List.of();List<String> result=new ArrayList<>();int n=a.length;
        if((c.equals("eco")||c.equals("money"))&&n==1&&s.hasPermission("servercore.command.eco")){for(String op:List.of("give","take","set","reset"))if(s.hasPermission("servercore.command.eco."+op))result.add(op);}
        else if((Set.of("eco","money").contains(c)&&n==2&&s.hasPermission("servercore.command.eco"))||(n==1&&(c.equals("pay")||c.equals("balance")&&s.hasPermission("servercore.command.balance.others")||c.equals("transactions")&&s.hasPermission("servercore.command.transactions.others")))){for(UUID id:ledger.accounts()){Player p=Bukkit.getPlayer(id);if(p==null||!(s instanceof Player viewer)||viewer.canSee(p))result.add(ledger.name(id));}for(Player p:Bukkit.getOnlinePlayers())if(!(s instanceof Player viewer)||viewer.canSee(p))result.add(p.getName());}
        else if(n==1&&Set.of("sell","worth","setworth").contains(c)){if(c.equals("sell")){result.add("hand");if(s.hasPermission("servercore.command.sell.all"))result.add("all");}for(Material m:Material.values())if(m.isItem()&&!m.isAir()&&!m.isLegacy())result.add(m.name().toLowerCase(Locale.ROOT));}
        String prefix=a[n-1].toLowerCase(Locale.ROOT);return result.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(prefix)).distinct().sorted().limit(100).toList();
    }
}
