package cz.servercore;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import java.util.*;
import java.io.IOException;

final class WorldExtras extends ModuleSupport implements Listener {
    static final Set<String> COMMANDS=Set.of("hologram","portal","elevator","spawner","spawnmob","recipe");
    private final Map<String,TextDisplay> displays=new HashMap<>();
    private final Set<NamespacedKey> recipes=new HashSet<>();
    private final Map<UUID,Long> portalCooldown=new HashMap<>();
    private record Point(UUID world,int x,int y,int z){static Point from(Location l){return new Point(l.getWorld().getUID(),l.getBlockX(),l.getBlockY(),l.getBlockZ());}}
    private final Map<Point,String> gates=new HashMap<>();
    WorldExtras(ServerCore p)throws Exception{super(p,"world-extra.yml");}
    void start(){reindex();for(String name:store.keys("recipes"))try{registerRecipe(name);}catch(RuntimeException ex){plugin.getLogger().warning("Recipe "+name+": "+ex);}Bukkit.getScheduler().runTaskTimer(plugin,this::holograms,1,100);}
    void close(){for(TextDisplay d:displays.values())d.remove();displays.clear();for(NamespacedKey key:recipes)Bukkit.removeRecipe(key);recipes.clear();}
    private void reindex(){gates.clear();for(String name:store.keys("portals")){Location l=store.location("portals."+name+".from");if(l!=null)gates.put(Point.from(l),name);}}
    @EventHandler public void worldLoad(org.bukkit.event.world.WorldLoadEvent e){reindex();}
    @EventHandler public void worldUnload(org.bukkit.event.world.WorldUnloadEvent e){UUID id=e.getWorld().getUID();gates.keySet().removeIf(x->x.world.equals(id));}
    private boolean loaded(Location l){return l!=null&&l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4);}
    private void holograms(){
        for(String name:new ArrayList<>(displays.keySet())){TextDisplay d=displays.get(name);if(!d.isValid()||!store.data.contains("holograms."+name)){d.remove();displays.remove(name);}}
        for(String name:store.keys("holograms")){String p="holograms."+name;Location l=store.location(p);if(!loaded(l)||displays.containsKey(name))continue;try{TextDisplay d=l.getWorld().spawn(l,TextDisplay.class,x->{x.setPersistent(false);x.setInvulnerable(true);x.setBillboard(Display.Billboard.CENTER);x.setSeeThrough(false);x.setText(color(store.data.getString(p+".text","").replace("|","\n")));});displays.put(name,d);}catch(RuntimeException ex){plugin.getLogger().warning("Hologram "+name+": "+ex.getMessage());}}
    }
    private void updateHologram(String name){TextDisplay d=displays.remove(name);if(d!=null)d.remove();holograms();}
    private EntityType entity(String raw){EntityType type=EntityType.valueOf(raw.toUpperCase(Locale.ROOT));need(type.isAlive()&&type.isSpawnable()&&type!=EntityType.PLAYER,"extra.range");return type;}
    private Material item(String raw){Material m=Material.matchMaterial(raw);need(m!=null&&m.isItem()&&!m.isAir()&&!m.isLegacy(),"eco.material");return m;}
    private ShapelessRecipe recipe(String name){
        String p="recipes."+name;Material output=item(store.data.getString(p+".result",""));int count=store.data.getInt(p+".count");need(count>=1&&count<=output.getMaxStackSize(),"extra.range");List<String> ingredients=store.data.getStringList(p+".ingredients");need(!ingredients.isEmpty()&&ingredients.size()<=9,"extra.range");
        ShapelessRecipe r=new ShapelessRecipe(new NamespacedKey(plugin,"recipe_"+name),new ItemStack(output,count));for(String raw:ingredients)r.addIngredient(item(raw));return r;
    }
    private void registerRecipe(String name){ShapelessRecipe r=recipe(name);need(Bukkit.addRecipe(r),"world.recipe.conflict");recipes.add(r.getKey());}
    private void list(CommandSender s,String path){Set<String> names=store.keys(path);say(s,names.isEmpty()?"extra.empty":"world.list",String.join(", ",names));}
    void execute(CommandSender s,String c,String[] a)throws IOException{
        need(a.length>=1,"extra.usage");String op=a[0].toLowerCase(Locale.ROOT);
        switch(c){
            case "hologram"->{permission(s,"servercore.command.hologram.manage");if(op.equals("list")){need(a.length==1,"extra.usage");list(s,"holograms");return;}need(a.length>=2,"extra.usage");String name=id(a[1]),k="holograms."+name;
                switch(op){case "create"->{need(a.length>=3&&!store.data.contains(k)&&store.keys("holograms").size()<200,"extra.state");Location l=player(s).getLocation().add(0,1.8,0);String text=shortText(a,2,500);change(()->{store.putLocation(k,l);store.data.set(k+".text",text);});}
                    case "text"->{need(store.data.contains(k)&&a.length>=3,"extra.usage");String text=shortText(a,2,500);change(()->store.data.set(k+".text",text));}
                    case "move"->{need(a.length==2&&store.data.contains(k),"extra.usage");Location l=player(s).getLocation().add(0,1.8,0);change(()->store.putLocation(k,l));}
                    case "remove"->{need(a.length==2&&store.data.contains(k),"extra.usage");change(()->store.data.set(k,null));}
                    default->throw new IllegalArgumentException("extra.usage");}updateHologram(name);}
            case "portal"->{if(op.equals("list")){need(a.length==1,"extra.usage");list(s,"portals");return;}permission(s,"servercore.command.portal.manage");need(a.length==2,"extra.usage");String name=id(a[1]),k="portals."+name;
                if(op.equals("setfrom")||op.equals("setto")){Location l=player(s).getLocation();need(plugin.safe(l),"mod.jailunsafe");need(store.data.contains(k)||store.keys("portals").size()<200,"extra.range");if(op.equals("setfrom"))need(!gates.containsKey(Point.from(l))||gates.get(Point.from(l)).equals(name),"extra.state");change(()->store.putLocation(k+(op.equals("setfrom")?".from":".to"),l));}
                else if(op.equals("remove")){need(store.data.contains(k),"extra.state");change(()->store.data.set(k,null));}else throw new IllegalArgumentException("extra.usage");reindex();}
            case "elevator"->{if(op.equals("list")){need(a.length==1,"extra.usage");list(s,"elevators");return;}need(a.length==3,"extra.usage");String name=id(a[1]),floor=id(a[2]),k="elevators."+name+"."+floor;Player p=player(s);
                if(op.equals("set")){permission(s,"servercore.command.elevator.manage");Location l=p.getLocation();need(plugin.safe(l),"mod.jailunsafe");need(store.keys("elevators").size()<100||store.data.contains("elevators."+name),"extra.range");need(store.keys("elevators."+name).size()<30||store.data.contains(k),"extra.range");change(()->store.putLocation(k,l));}
                else if(op.equals("remove")){permission(s,"servercore.command.elevator.manage");need(store.data.contains(k),"extra.state");change(()->store.data.set(k,null));}
                else if(op.equals("go")){permission(s,"servercore.command.elevator.use");Location target=store.location(k);need(target!=null&&target.getWorld().equals(p.getWorld()),"extra.state");boolean near=false;for(String f:store.keys("elevators."+name)){Location l=store.location("elevators."+name+"."+f);if(l!=null&&l.getWorld().equals(p.getWorld())&&l.distanceSquared(p.getLocation())<=4){near=true;break;}}need(near,"world.elevator.near");plugin.extraTeleport(p,target);return;}
                else throw new IllegalArgumentException("extra.usage");}
            case "spawner"->{Player p=player(s);Block b=p.getTargetBlockExact(6);need(b!=null&&b.getState() instanceof CreatureSpawner,"world.spawner.target");CreatureSpawner sp=(CreatureSpawner)b.getState();
                if(op.equals("info")){need(a.length==1,"extra.usage");say(s,"world.spawner.info",sp.getSpawnedType(),sp.getMinSpawnDelay(),sp.getMaxSpawnDelay(),sp.getSpawnCount());return;}
                permission(s,"servercore.command.spawner.manage");
                if(op.equals("type")){need(a.length==2,"extra.usage");sp.setSpawnedType(entity(a[1]));}
                else if(op.equals("delay")){need(a.length==3,"extra.usage");int min=integer(a[1],20,12000),max=integer(a[2],min,12000);if(max<sp.getMinSpawnDelay()){sp.setMinSpawnDelay(min);sp.setMaxSpawnDelay(max);}else{sp.setMaxSpawnDelay(max);sp.setMinSpawnDelay(min);}}
                else if(op.equals("count")){need(a.length==2,"extra.usage");sp.setSpawnCount(integer(a[1],1,16));}
                else throw new IllegalArgumentException("extra.usage");need(sp.update(false,false),"extra.state");}
            case "spawnmob"->{need(a.length<=2,"extra.usage");Player p=player(s);EntityType type=entity(a[0]);int count=a.length==2?integer(a[1],1,10):1;Location l=p.getLocation();need(plugin.safe(l),"mod.jailunsafe");for(int i=0;i<count;i++)l.getWorld().spawnEntity(l,type);}
            case "recipe"->{permission(s,"servercore.command.recipe.manage");if(op.equals("list")){need(a.length==1,"extra.usage");list(s,"recipes");return;}need(a.length>=2,"extra.usage");String name=id(a[1]),path="recipes."+name;NamespacedKey key=new NamespacedKey(plugin,"recipe_"+name);
                if(op.equals("add")){need(a.length>=5&&a.length<=13&&!store.data.contains(path)&&store.keys("recipes").size()<100,"extra.usage");Material output=item(a[2]);int count=integer(a[3],1,output.getMaxStackSize());List<String> ingredients=new ArrayList<>();for(int i=4;i<a.length;i++)ingredients.add(item(a[i]).name());ShapelessRecipe candidate=new ShapelessRecipe(key,new ItemStack(output,count));for(String m:ingredients)candidate.addIngredient(Material.valueOf(m));need(Bukkit.addRecipe(candidate),"world.recipe.conflict");try{change(()->{store.data.set(path+".result",output.name());store.data.set(path+".count",count);store.data.set(path+".ingredients",ingredients);});recipes.add(key);}catch(IOException|RuntimeException ex){Bukkit.removeRecipe(key);throw ex;}}
                else if(op.equals("remove")){need(a.length==2&&store.data.contains(path),"extra.usage");change(()->store.data.set(path,null));if(recipes.remove(key))Bukkit.removeRecipe(key);}
                else throw new IllegalArgumentException("extra.usage");}
            default->throw new IllegalArgumentException("extra.usage");
        }
        say(s,"extra.saved");audit(s,c+" "+op);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void move(PlayerMoveEvent e){if(e instanceof PlayerTeleportEvent||e.getTo()==null)return;Point to=Point.from(e.getTo());if(to.equals(Point.from(e.getFrom())))return;String name=gates.get(to);Player p=e.getPlayer();UUID id=p.getUniqueId();if(name==null||!p.hasPermission("servercore.command.portal.use")||portalCooldown.getOrDefault(id,0L)>System.currentTimeMillis())return;
        portalCooldown.put(id,System.currentTimeMillis()+3000);Bukkit.getScheduler().runTask(plugin,()->{if(!p.isOnline()||!p.hasPermission("servercore.command.portal.use")||!Point.from(p.getLocation()).equals(to)||!name.equals(gates.get(to)))return;Location l=store.location("portals."+name+".to");if(l!=null)try{plugin.extraTeleport(p,l);}catch(IllegalArgumentException ex){say(p,ex.getMessage());}});}
    @EventHandler public void quit(PlayerQuitEvent e){portalCooldown.remove(e.getPlayer().getUniqueId());}
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==1)return filter(switch(c){case "hologram"->List.of("create","text","move","remove","list");case "portal"->List.of("setfrom","setto","remove","list");case "elevator"->List.of("set","go","remove","list");case "spawner"->List.of("info","type","delay","count");case "recipe"->List.of("add","remove","list");case "spawnmob"->Arrays.stream(EntityType.values()).filter(e->e.isAlive()&&e.isSpawnable()).map(e->e.name().toLowerCase(Locale.ROOT)).toList();default->List.of();},a[0]);if(a.length==2){if(c.equals("spawner")&&a[0].equalsIgnoreCase("type"))return filter(Arrays.stream(EntityType.values()).filter(e->e.isAlive()&&e.isSpawnable()).map(e->e.name().toLowerCase(Locale.ROOT)).toList(),a[1]);String path=switch(c){case "hologram"->"holograms";case "portal"->"portals";case "elevator"->"elevators";case "recipe"->"recipes";default->"";};if(!path.isEmpty())return filter(store.keys(path),a[1]);}if(a.length==3&&c.equals("elevator")&&a[1].matches("[a-zA-Z0-9_-]{1,32}"))return filter(store.keys("elevators."+a[1].toLowerCase(Locale.ROOT)),a[2]);return List.of();}
}
