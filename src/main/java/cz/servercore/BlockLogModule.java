package cz.servercore;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;

final class BlockLogModule implements Listener {
    private final ServerCore plugin;private final BlockJournal journal;
    private final Set<UUID> inspectors=new HashSet<>();
    private final Map<UUID,Pending> pending=new HashMap<>();
    private boolean failed;
    private record ContainerView(BlockJournal.Position point,Map<String,Integer> counts){}
    private final Map<UUID,ContainerView> containerViews=new HashMap<>();
    private record Pending(long expires,List<BlockJournal.Entry> records){}
    BlockLogModule(ServerCore p){plugin=p;BlockJournal loaded=null;try{loaded=new BlockJournal(p.getDataFolder().toPath().resolve("blocks.tsv"),50000);}catch(IOException ex){failed=true;p.getLogger().severe("Block journal unavailable: "+ex);}journal=loaded;}
    private void require(boolean ok,String key){if(!ok)throw new IllegalArgumentException(key);}
    private void tell(CommandSender s,String key,Object... values){String text=plugin.tr(key);for(int i=0;i<values.length;i++)text=text.replace("{"+i+"}",String.valueOf(values[i]));plugin.tell(s,text);}
    private BlockJournal.Position pos(Block b){return new BlockJournal.Position(b.getWorld().getUID(),b.getX(),b.getY(),b.getZ());}
    private BlockJournal.Position pos(Player p){return pos(p.getLocation().getBlock());}
    private boolean enabled(){return plugin.getConfig().getBoolean("blocklog.enabled",true)&&!failed;}
    // Conservative allowlist: single, ordinary blocks, no inventories, fluids,
    // gravity, redstone, plants or multiblock structures.
    private boolean basic(Material m){
        String n=m.name();return m.isAir()||Set.of("STONE","COBBLESTONE","MOSSY_COBBLESTONE","DIRT","GRASS_BLOCK","COARSE_DIRT","DEEPSLATE","COBBLED_DEEPSLATE","ANDESITE","DIORITE","GRANITE","BRICKS","GLASS","OBSIDIAN","NETHERRACK","END_STONE","STONE_BRICKS","POLISHED_ANDESITE","POLISHED_DIORITE","POLISHED_GRANITE").contains(n)||n.endsWith("_PLANKS")||n.endsWith("_WOOL")||n.endsWith("_CONCRETE")||n.endsWith("_TERRACOTTA")||n.endsWith("_STAINED_GLASS");
    }
    private void record(Player p,Block b,String action,BlockData before,BlockData after,boolean simple){
        if(!enabled())return;
        try{journal.append(System.currentTimeMillis(),p.getUniqueId(),p.getName(),pos(b),action,before.getAsString(),after.getAsString(),simple&&basic(before.getMaterial())&&basic(after.getMaterial()));}
        catch(IOException e){failed=true;plugin.getLogger().severe("Block journal stopped after write failure; rollback unavailable: "+e);}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void place(BlockPlaceEvent e){
        if(e instanceof BlockMultiPlaceEvent multi){for(BlockState old:multi.getReplacedBlockStates())record(e.getPlayer(),old.getBlock(),"PLACE",old.getBlockData(),old.getBlock().getBlockData(),false);return;}
        record(e.getPlayer(),e.getBlockPlaced(),"PLACE",e.getBlockReplacedState().getBlockData(),e.getBlockPlaced().getBlockData(),!(e.getBlockReplacedState() instanceof TileState)&&!(e.getBlockPlaced().getState() instanceof TileState));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void broken(BlockBreakEvent e){
        Block b=e.getBlock();record(e.getPlayer(),b,"BREAK",b.getBlockData(),Material.AIR.createBlockData(),!(b.getState() instanceof TileState));
    }
    private void systemChange(Block b,String action,UUID actor,String name,BlockData after){
        if(!enabled())return;try{journal.append(System.currentTimeMillis(),actor,name,pos(b),action,b.getBlockData().getAsString(),after.getAsString(),false);}catch(IOException ex){failed=true;plugin.getLogger().severe("Block journal stopped: "+ex);}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void entityExplosion(org.bukkit.event.entity.EntityExplodeEvent e){for(Block b:e.blockList())systemChange(b,"EXPLOSION",e.getEntity().getUniqueId(),e.getEntityType().name(),Material.AIR.createBlockData());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void blockExplosion(BlockExplodeEvent e){for(Block b:e.blockList())systemChange(b,"EXPLOSION",new UUID(0,0),"SYSTEM",Material.AIR.createBlockData());}
    private Map<String,Integer> contents(org.bukkit.inventory.Inventory inventory){
        Map<String,Integer> counts=new TreeMap<>();for(var item:inventory.getContents())if(item!=null&&!item.getType().isAir())counts.merge(item.getType().name(),item.getAmount(),Integer::sum);return counts;
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void chestOpen(org.bukkit.event.inventory.InventoryOpenEvent e){
        if(!(e.getPlayer() instanceof Player p)||!enabled())return;Location l=e.getInventory().getLocation();
        if(l!=null&&l.getBlock().getState() instanceof Container){systemChange(l.getBlock(),"CONTAINER_OPEN",p.getUniqueId(),p.getName(),l.getBlock().getBlockData());containerViews.put(p.getUniqueId(),new ContainerView(pos(l.getBlock()),contents(e.getInventory())));}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void chestClose(org.bukkit.event.inventory.InventoryCloseEvent e){
        if(!(e.getPlayer() instanceof Player p))return;ContainerView v=containerViews.remove(p.getUniqueId());if(v==null||!enabled())return;Location l=e.getInventory().getLocation();if(l==null||!v.point.equals(pos(l.getBlock())))return;
        Map<String,Integer> after=contents(e.getInventory());if(v.counts.equals(after))return;
        // Observed net changes across an open session (not proof of attribution with other viewers/hoppers).
        try{journal.append(System.currentTimeMillis(),p.getUniqueId(),p.getName(),v.point,"CONTAINER_OBSERVED",v.counts.toString(),after.toString(),false);}catch(IOException ex){failed=true;plugin.getLogger().severe("Container audit stopped: "+ex);}
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void burn(BlockBurnEvent e){systemChange(e.getBlock(),"BURN",new UUID(0,0),"SYSTEM",Material.AIR.createBlockData());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void pistonExtend(BlockPistonExtendEvent e){for(Block b:e.getBlocks()){systemChange(b,"PISTON",new UUID(0,0),"SYSTEM",b.getBlockData());Block d=b.getRelative(e.getDirection());systemChange(d,"PISTON",new UUID(0,0),"SYSTEM",d.getBlockData());}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void pistonRetract(BlockPistonRetractEvent e){for(Block b:e.getBlocks()){systemChange(b,"PISTON",new UUID(0,0),"SYSTEM",b.getBlockData());Block d=b.getRelative(e.getDirection());systemChange(d,"PISTON",new UUID(0,0),"SYSTEM",d.getBlockData());}}

    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void inspect(PlayerInteractEvent e){
        Player p=e.getPlayer();if(journal==null||!inspectors.contains(p.getUniqueId())||!p.hasPermission("servercore.command.blocklog")||!p.hasPermission("servercore.blocklog.inspect")||e.getClickedBlock()==null||e.getHand()!=org.bukkit.inventory.EquipmentSlot.HAND)return;
        if(e.getAction()!=Action.LEFT_CLICK_BLOCK&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
        e.setCancelled(true);Block b=e.getClickedBlock();BlockJournal.Position point=pos(b);
        if(e.getAction()==Action.RIGHT_CLICK_BLOCK&&e.getBlockFace()!=null)point=pos(b.getRelative(e.getBlockFace()));
        show(p,journal.at(point));
    }
    @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();inspectors.remove(id);pending.remove(id);containerViews.remove(id);}
    private void show(CommandSender p,List<BlockJournal.Entry> list){if(list.isEmpty()){tell(p,"blocklog.empty");return;}for(var e:list)tell(p,"blocklog.row",Instant.ofEpochMilli(e.time()),e.name(),e.action(),e.pos().x(),e.pos().y(),e.pos().z(),e.before(),e.after());}
    void execute(CommandSender s,String[] a){
        if(a.length==0){tell(s,"blocklog.usage");return;}
        String c=a[0].toLowerCase(Locale.ROOT);
        if(c.equals("status")){require(a.length==1,"blocklog.usage");tell(s,"blocklog.status",journal==null?0:journal.size(),enabled());return;}
        require(journal!=null,"blocklog.disabled");
        require(s instanceof Player,"Tento příkaz vyžaduje hráče.");Player p=(Player)s;UUID id=p.getUniqueId();
        switch(c){
            case "inspect"->{require(a.length==1,"blocklog.usage");require(s.hasPermission("servercore.blocklog.inspect"),"eco.permission");if(!inspectors.add(id)){inspectors.remove(id);tell(p,"blocklog.inspect.off");}else tell(p,"blocklog.inspect.on");}
            case "near"->{require(a.length==1,"blocklog.usage");require(s.hasPermission("servercore.blocklog.lookup"),"eco.permission");show(p,journal.query(pos(p),5,System.currentTimeMillis()-86400000,"*",false,15));}
            case "lookup","rollback"->{boolean rollback=c.equals("rollback");require(s.hasPermission("servercore.blocklog."+(rollback?"rollback":"lookup")),"eco.permission");require(a.length>=3&&a.length<=4,"blocklog.usage");if(rollback){pending.remove(id);require(enabled(),"blocklog.disabled");require(!a[1].equals("*"),"blocklog.who");}
                long time=Rules.seconds(a[2]);require(time>0&&time<=604800,"blocklog.range");int radius=a.length==4?Integer.parseInt(a[3]):10;require(radius>0&&radius<=64,"blocklog.range");var list=journal.query(pos(p),radius,System.currentTimeMillis()-time*1000,a[1],rollback,rollback?201:20);
                if(!rollback){show(p,list);return;}require(list.size()<=200,"blocklog.toomany");if(list.isEmpty()){tell(p,"blocklog.empty");return;}pending.put(id,new Pending(System.currentTimeMillis()+30000,List.copyOf(list)));show(p,list.subList(0,Math.min(5,list.size())));tell(p,"blocklog.preview",list.size());}
            case "confirm"->{require(a.length==1,"blocklog.usage");require(s.hasPermission("servercore.blocklog.rollback"),"eco.permission");require(enabled(),"blocklog.disabled");Pending plan=pending.remove(id);require(plan!=null&&plan.expires>=System.currentTimeMillis(),"blocklog.expired");int done=0,skip=0;
                for(BlockJournal.Entry e:plan.records){World w=Bukkit.getWorld(e.pos().world());if(!journal.latest(e)||w==null||!w.isChunkLoaded(e.pos().x()>>4,e.pos().z()>>4)||e.pos().y()<w.getMinHeight()||e.pos().y()>=w.getMaxHeight()){skip++;continue;}
                    Block b=w.getBlockAt(e.pos().x(),e.pos().y(),e.pos().z());if(b.getState() instanceof TileState||!b.getBlockData().getAsString().equals(e.after())){skip++;continue;}
                    BlockData old;try{old=Bukkit.createBlockData(e.before());}catch(IllegalArgumentException ex){skip++;continue;}
                    if(!basic(old.getMaterial())||!basic(b.getType())){skip++;continue;}
                    if(!old.getMaterial().isAir()&&!w.getNearbyEntities(b.getLocation().add(.5,.5,.5),.5,.5,.5).isEmpty()){skip++;continue;}
                    try{journal.append(System.currentTimeMillis(),p.getUniqueId(),p.getName(),e.pos(),"ROLLBACK",e.after(),e.before(),false);b.setBlockData(old,false);done++;}
                    catch(IOException ex){failed=true;plugin.getLogger().severe("Rollback journal failure: "+ex);skip+=plan.records.size()-done-skip;break;}
                }tell(p,"blocklog.done",done,skip);plugin.getLogger().info(p.getName()+" rollback applied="+done+" skipped="+skip);}
            default->throw new IllegalArgumentException("blocklog.usage");
        }
    }
    List<String> tabs(CommandSender s,String[] a){if(a.length==0)return List.of();List<String> opts=new ArrayList<>();if(a.length==1){opts.add("status");if(s.hasPermission("servercore.blocklog.inspect"))opts.add("inspect");if(s.hasPermission("servercore.blocklog.lookup"))opts.addAll(List.of("near","lookup"));if(s.hasPermission("servercore.blocklog.rollback"))opts.addAll(List.of("rollback","confirm"));}else if(a.length==2&&(a[0].equalsIgnoreCase("lookup")||a[0].equalsIgnoreCase("rollback"))){for(Player p:Bukkit.getOnlinePlayers())if(!(s instanceof Player v)||v.canSee(p))opts.add(p.getName());if(a[0].equalsIgnoreCase("lookup"))opts.add("*");}else if(a.length==3)opts.addAll(List.of("5m","1h","1d"));else if(a.length==4)opts.addAll(List.of("5","10","20","64"));String prefix=a[a.length-1].toLowerCase(Locale.ROOT);return opts.stream().filter(t->t.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();}
}
