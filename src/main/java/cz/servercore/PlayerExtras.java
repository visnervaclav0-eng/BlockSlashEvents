package cz.servercore;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.scoreboard.*;
import java.util.*;
import java.io.IOException;

final class PlayerExtras extends ModuleSupport implements Listener {
    static final Set<String> COMMANDS=Set.of("afk","afklist","daily","stats","mail","bank","flycharge","elytraboost","scoreboard");
    private final EconomyModule economy;
    private final ModerationModule mod;
    private final Map<UUID,Long> activity=new HashMap<>(),mailCooldown=new HashMap<>(),boostCooldown=new HashMap<>();
    private final Set<UUID> afk=new HashSet<>();
    private record Board(Scoreboard original,Scoreboard board,Objective objective){}
    private final Map<UUID,Board> boards=new HashMap<>();
    PlayerExtras(ServerCore p,EconomyModule economy,ModerationModule mod)throws Exception{super(p,"players-extra.yml");this.economy=economy;this.mod=mod;}
    void start(){for(Player p:Bukkit.getOnlinePlayers())activity.put(p.getUniqueId(),System.currentTimeMillis());Bukkit.getScheduler().runTaskTimer(plugin,this::tick,20,20);}
    private String path(UUID id){return "players."+id;}
    private void active(Player p){activity.put(p.getUniqueId(),System.currentTimeMillis());if(afk.remove(p.getUniqueId()))say(p,"extra.afk.off");}
    @EventHandler public void join(PlayerJoinEvent e){Player p=e.getPlayer();active(p);int n=store.data.getStringList(path(p.getUniqueId())+".mail").size();if(n>0)say(p,"extra.mail.count",n);}
    @EventHandler public void quit(PlayerQuitEvent e){Player p=e.getPlayer();UUID id=p.getUniqueId();activity.remove(id);afk.remove(id);mailCooldown.remove(id);boostCooldown.remove(id);closeBoard(p);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void move(PlayerMoveEvent e){Location to=e.getTo();if(to!=null&&(e.getFrom().getX()!=to.getX()||e.getFrom().getY()!=to.getY()||e.getFrom().getZ()!=to.getZ()||e.getFrom().getYaw()!=to.getYaw()||e.getFrom().getPitch()!=to.getPitch()))active(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void interact(PlayerInteractEvent e){active(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void chat(AsyncPlayerChatEvent e){Player p=e.getPlayer();Bukkit.getScheduler().runTask(plugin,()->{if(p.isOnline())active(p);});}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void command(PlayerCommandPreprocessEvent e){String[] cmd=e.getMessage().toLowerCase(Locale.ROOT).split(" ");if(!cmd[0].endsWith("afk")&&!(cmd[0].endsWith("servercore")&&cmd.length>1&&cmd[1].equals("afk")))active(e.getPlayer());}
    private void tick(){
        long idle=Math.max(30,Math.min(86400,plugin.getConfig().getLong("extras.afk-seconds",300)))*1000L;
        for(Player p:Bukkit.getOnlinePlayers()){UUID u=p.getUniqueId();if(System.currentTimeMillis()-activity.getOrDefault(u,System.currentTimeMillis())>=idle&&afk.add(u))say(p,"extra.afk.on");
            Board b=boards.get(u);if(b!=null){if(p.getScoreboard()!=b.board){boards.remove(u);continue;}render(p,b);}}
    }
    private void render(Player p,Board b){
        List<String> rows=List.of(color("&7"+plugin.tr("extra.board.money")+": &a"+economy.format(economy.ledger.balance(p.getUniqueId()))),color("&7"+plugin.tr("extra.board.online")+": &f"+Bukkit.getOnlinePlayers().stream().filter(p::canSee).count()),color("&7"+plugin.tr("extra.board.world")+": &b"+p.getWorld().getName()),color("&7"+plugin.tr("extra.board.ping")+": &f"+p.getPing()+"ms"));
        Set<String> current=new HashSet<>(b.board.getEntries());for(String old:current)if(!rows.contains(old))b.board.resetScores(old);for(int i=0;i<rows.size();i++){String row=rows.get(i);if(row.length()>100)row=row.substring(0,100);b.objective.getScore(row).setScore(rows.size()-i);}
    }
    private void closeBoard(Player p){Board b=boards.remove(p.getUniqueId());if(b!=null&&p.getScoreboard()==b.board)p.setScoreboard(b.original);}
    void close(){for(Player p:Bukkit.getOnlinePlayers())closeBoard(p);}
    void execute(CommandSender s,String c,String[] a)throws IOException{
        if(c.equals("afklist")){need(a.length==0,"extra.usage");List<String> list=Bukkit.getOnlinePlayers().stream().filter(p->afk.contains(p.getUniqueId())&&(!(s instanceof Player v)||v.canSee(p))).map(Player::getName).toList();say(s,"extra.afk.list",String.join(", ",list));return;}
        if(c.equals("stats")){need(a.length<=1,"extra.usage");if(a.length>0)permission(s,"servercore.command.stats.others");Player p=a.length==0?player(s):known(s,a[0]).getPlayer();need(p!=null,"Hráč není online.");say(s,"extra.stats",p.getName(),p.getStatistic(Statistic.PLAY_ONE_MINUTE)/1200,p.getStatistic(Statistic.PLAYER_KILLS),p.getStatistic(Statistic.DEATHS),p.getStatistic(Statistic.MOB_KILLS));return;}
        Player p=player(s);UUID u=p.getUniqueId();String key=path(u);
        switch(c){
            case "afk"->{need(a.length==0,"extra.usage");if(afk.contains(u))active(p);else{afk.add(u);say(p,"extra.afk.on");}}
            case "daily"->{need(a.length==0,"extra.usage");economy.ledger.register(u,p.getName());long amount=Ledger.parse(plugin.getConfig().getString("extras.daily-money","25.00"));long day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toEpochDay();economy.ledger.daily(u,day,amount,p.getName());say(p,"extra.daily",economy.format(amount));}
            case "bank"->{need(a.length==0||a.length==2,"extra.usage");economy.ledger.register(u,p.getName());if(a.length==2){need(Set.of("deposit","withdraw").contains(a[0].toLowerCase(Locale.ROOT)),"extra.usage");economy.ledger.bankMove(u,Ledger.parse(a[1]),a[0].equalsIgnoreCase("deposit"),p.getName());}say(p,"extra.bank",economy.format(economy.ledger.bank(u)),economy.format(economy.ledger.balance(u)));}
            case "mail"->{need(a.length>0,"extra.usage");String op=a[0].toLowerCase(Locale.ROOT);switch(op){
                case "send"->{need(a.length>=3&&!mod.muted(p),"extra.usage");OfflinePlayer t=known(s,a[1]);need(!u.equals(t.getUniqueId()),"mod.self");long now=System.currentTimeMillis();need(mailCooldown.getOrDefault(u,0L)<=now,"extra.cooldown");String target=path(t.getUniqueId())+".mail";String msg=shortText(a,2,250).replace('§',' ');List<String> rows=new ArrayList<>(store.data.getStringList(target));need(rows.size()<50,"extra.mail.full");need(!store.data.getBoolean(path(t.getUniqueId())+".mail-off"),"extra.mail.off");rows.add(java.time.Instant.now().toString()+" | "+p.getName()+": "+msg);change(()->store.data.set(target,rows));mailCooldown.put(u,now+3000);say(s,"extra.saved");if(t.getPlayer()!=null)say(t.getPlayer(),"extra.mail.count",rows.size());}
                case "read"->{need(a.length<=2,"extra.usage");int page=a.length==2?integer(a[1],1,5):1;List<String> rows=store.data.getStringList(key+".mail");int begin=(page-1)*10;if(begin>=rows.size())say(s,"extra.empty");else rows.subList(begin,Math.min(begin+10,rows.size())).forEach(p::sendMessage);}
                case "clear"->{need(a.length==2&&a[1].equalsIgnoreCase("confirm"),"extra.usage");change(()->store.data.set(key+".mail",null));say(s,"extra.saved");}
                case "toggle"->{need(a.length==1,"extra.usage");boolean off=!store.data.getBoolean(key+".mail-off");change(()->store.data.set(key+".mail-off",off));say(p,off?"extra.mail.off":"extra.mail.on");}
                default->throw new IllegalArgumentException("extra.usage");}}
            case "flycharge"->{need(a.length==1,"extra.usage");permission(s,"servercore.command.flycharge");int seconds=integer(a[0],1,3600);need(!p.getAllowFlight()&&p.getGameMode()==GameMode.SURVIVAL&&!mod.jailed(u),"extra.state");need(plugin.getConfig().getBoolean("extras.flycharge-enabled",false),"extra.disabled");long cost=Math.multiplyExact(seconds,Ledger.parse(plugin.getConfig().getString("extras.flycharge-per-second","0.10")));need(cost>0&&cost<=Ledger.MAX,"eco.amount");economy.ledger.register(u,p.getName());economy.ledger.change(u,"take",cost,p.getName());plugin.beginChargedFlight(p,seconds);say(p,"extra.flight",seconds,economy.format(cost));}
            case "elytraboost"->{need(a.length==0&&p.isGliding()&&!mod.jailed(u),"extra.state");long now=System.currentTimeMillis();need(boostCooldown.getOrDefault(u,0L)<=now,"extra.cooldown");double speed=Math.max(.5,Math.min(2,plugin.getConfig().getDouble("extras.elytra-speed",1.3)));p.setVelocity(p.getLocation().getDirection().multiply(speed));boostCooldown.put(u,now+10000);say(p,"extra.boost");}
            case "scoreboard"->{need(a.length==0,"extra.usage");if(boards.containsKey(u)){closeBoard(p);say(p,"extra.board.off");return;}var manager=Objects.requireNonNull(Bukkit.getScoreboardManager());need(p.getScoreboard()==manager.getMainScoreboard(),"extra.board.conflict");Scoreboard board=manager.getNewScoreboard();Objective o=board.registerNewObjective("servercore","dummy",color("&bServerCore"));o.setDisplaySlot(DisplaySlot.SIDEBAR);Board b=new Board(p.getScoreboard(),board,o);boards.put(u,b);render(p,b);p.setScoreboard(board);say(p,"extra.board.on");}
            default->throw new IllegalArgumentException("extra.usage");
        }
    }
    List<String> tabs(CommandSender s,String c,String[] a){if(a.length==1)return filter(switch(c){case "bank"->List.of("deposit","withdraw");case "mail"->List.of("read","send","clear","toggle");case "flycharge"->List.of("30","60","300");case "stats"->s.hasPermission("servercore.command.stats.others")?names(s):List.of();default->List.of();},a[0]);if(c.equals("mail")&&a.length==2&&a[0].equalsIgnoreCase("send"))return filter(names(s),a[1]);return List.of();}
}
