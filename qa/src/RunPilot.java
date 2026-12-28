package own.lab.run;
import java.util.*;
import java.nio.file.*;
import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.attribute.*;
import org.bukkit.potion.*;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import pl.mrstudios.deathrun.plugin.Entrypoint;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import pl.mrstudios.deathrun.classic.strafe.ClassicStrafeService;
import pl.mrstudios.deathrun.classic.death.DeathNavigatorService;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.classic.playtest.ClassicPlaytestService;

/** Loopback console lab only. Not distributed in the server plugin. */
public final class RunPilot extends JavaPlugin {
    final Map<Long,String> surface=new TreeMap<>();
    String scan(String name,boolean remember) {
        var rt=Objects.requireNonNull(arenas.runtimeByMapId(name));
        var w=rt.map().arenaWaitingLobbyLocation.getWorld();
        if(remember)surface.clear();
        int sum=0;
        var example=new StringJoiner(",");
        boolean port=name.equals("kite-harbor");
        for(int x=(port?-9:-8);x<=(port?15:12);x++) for(int z=-1;z<(port?248:204);z++)
            for(int y=(port?101:196);y<=(port?111:208);y++){
            var b=w.getBlockAt(x,y,z); long key=b.getBlockKey();
            String state=b.isEmpty()?"-":b.getBlockData().getAsString();
            if(remember)surface.put(key,state);
            else if(!state.equals(surface.get(key))){
                if(sum<8)example.add(x+"/"+y+"/"+z+"/"+surface.get(key)+"→"+state);
                sum++;
            }
        }
        var counts=new TreeMap<String,Integer>();
        for(Entity e:w.getEntities())if(!(e instanceof Player))counts.merge(e.getType().toString(),1,Integer::sum);
        return "cells="+surface.size()+" diff="+sum+" first="+example+" entities="+counts;
    }
    final Map<UUID,Set<NamespacedKey>> knownRecipes=new HashMap<>();
    String hud(Player p) {
        var board=p.getScoreboard();
        var objective=board.getObjective(org.bukkit.scoreboard.DisplaySlot.SIDEBAR);
        if(objective==null)return "panel=none";
        var plain=PlainTextComponentSerializer.plainText();
        var contents=new StringJoiner("|");
        var keys=board.getEntries().stream().sorted().toList();
        for(String entry:keys){
            var row=objective.getScore(entry).customName();
            contents.add(row==null?entry:plain.serialize(row));
        }
        return "panel="+System.identityHashCode(board)+" name="+plain.serialize(objective.displayName())+
            " numbers="+(io.papermc.paper.scoreboard.numbers.NumberFormat.blank().equals(objective.numberFormat())?"hidden":"shown")+
            " rows="+keys.size()+" visible="+keys.stream()
                .filter(k -> !k.startsWith("#") && objective.getScore(k).isScoreSet()).limit(15).count()+
            " text="+contents;
    }

    final Map<UUID,org.bukkit.util.Vector> motion=new HashMap<>();
    int blasts;
    private int interfere=-1;
    private String rule="";
    Entrypoint dr;
    ArenaManager arenas;
    final StringBuilder ticks = new StringBuilder("tick,ms,label,phase,online,active\n");
    String label = "boot";boolean gauge;
    boolean countDepartures, cancelDeparture;
    int staff, internal;
    final Map<String,Integer> deliveries=new TreeMap<>();
    final Set<Integer> travelTicks=new TreeSet<>();
    @Override public void onDisable() {
        if(!gauge)return;
        try {Files.writeString(Path.of("measured.csv"),ticks,StandardOpenOption.CREATE_NEW);}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    @Override public void onEnable() {
        var s=getServer();
        if (!s.getIp().equals("127.0.0.1") || s.getPort()!=26352 ||
          !Files.isRegularFile(Path.of(".run-lab")) || !s.getWorlds().getFirst().getName().equals("lab_primary"))
            throw new IllegalStateException("Local disposable world required");
        gauge=Files.isRegularFile(Path.of(".measure"));
        s.getPluginManager().registerEvents(new org.bukkit.event.Listener(){
            @org.bukkit.event.EventHandler
            public void observe(com.destroystokyo.paper.event.server.ServerTickEndEvent e){
                if(!gauge)return;
                var w=Bukkit.getWorld(new NamespacedKey("sjrun","kite_port_v1"));
                var runtime=arenas.runtimeByMapId("kite-harbor");
                String phase=w==null?"unset":(runtime==null?"preload":runtime.arena().getGameState().name());
                ticks.append(e.getTickNumber()).append(',').append(e.getTickDuration()).append(',').append(label)
                    .append(',').append(phase).append(',').append(s.getOnlinePlayers().size())
                    .append(',').append(runtime==null?0:runtime.arena().getUsers().size()).append((char)10);
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR,ignoreCancelled=true)
            public void delivery(org.bukkit.event.player.PlayerTeleportEvent e){
                if(!countDepartures || !e.getFrom().getWorld().getKey().getNamespace().equals("sjrun"))return;
                if(e.getTo().getWorld()==e.getFrom().getWorld()){internal++;return;}
                deliveries.merge(e.getPlayer().getName(),1,Integer::sum);
                travelTicks.add(Bukkit.getCurrentTick());
                if(cancelDeparture) {
                    cancelDeparture=false;
                    Bukkit.getScheduler().runTask(RunPilot.this,()->{
                        staff++;
                        arenas.forceStopMap("kite-harbor");
                    });
                }
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR,ignoreCancelled=true)
            public void velocity(org.bukkit.event.player.PlayerVelocityEvent e){
                if(e.getPlayer().getWorld().getKey().getNamespace().equals("sjrun") && e.getVelocity().lengthSquared()>.055)
                    motion.put(e.getPlayer().getUniqueId(),e.getVelocity().clone());
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR,ignoreCancelled=true)
            public void explosion(org.bukkit.event.entity.EntityExplodeEvent e){
                if(e.getLocation().getWorld().getKey().getNamespace().equals("sjrun"))blasts++;
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.LOWEST)
            public void input(org.bukkit.event.player.PlayerInteractEvent event){
                if (!event.getPlayer().getWorld().getKey().getNamespace().equals("sjrun")) return;
                getLogger().info("DRHAND "+event.getPlayer().getName()+" tick="+org.bukkit.Bukkit.getCurrentTick()+" type="+event.getAction()+" block="+
                    (event.getClickedBlock()==null?"-":event.getClickedBlock().getType())+" item="+(event.getItem()==null?"-":event.getItem().getType())+
                    " state="+event.useInteractedBlock()+"/"+event.useItemInHand());
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST,ignoreCancelled=true)
            public void change(org.bukkit.event.player.PlayerTeleportEvent event) {
                if(interfere<0 || !event.getPlayer().getName().equals("Lab%02d".formatted(interfere)))return;
                if(rule.equals("exit-warp")){
                    interfere=-1;
                    arenas.leaveCurrentMap(event.getPlayer(),false);
                    return;
                }
                if(rule.equals("cancel"))event.setCancelled(true);
                if(rule.equals("move"))event.setTo(event.getTo().clone().add(5,0,0));
            }
            @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.HIGHEST,ignoreCancelled=true)
            public void mode(org.bukkit.event.player.PlayerGameModeChangeEvent event){
                if (rule.equals("exit-mode") && interfere>=0 && event.getPlayer().getName().equals("Lab%02d".formatted(interfere))) {
                    interfere=-1;
                    arenas.leaveCurrentMap(event.getPlayer(),false);
                    return;
                }
                if(rule.equals("mode") && interfere>=0 && event.getPlayer().getName().equals("Lab%02d".formatted(interfere)))
                    event.setCancelled(true);
            }
        },this);
        dr=(Entrypoint)Bukkit.getPluginManager().getPlugin("DeathRun");
        arenas=dr.getArenaManager();
        if(s.getPluginCommand("drtest")==null)throw new IllegalStateException();
        s.getPluginCommand("drtest").setPermission(null); // direct console sender only
    }
    static Player who(String number) {
        int n=Integer.parseInt(number);
        if(n<1||n>24)throw new IllegalArgumentException("lab index");
        Player p=Objects.requireNonNull(Bukkit.getPlayerExact("Lab%02d".formatted(n)),"offline");
        if(!p.getAddress().getAddress().isLoopbackAddress())throw new IllegalArgumentException("not local");
        return p;
    }
    static String item(ItemStack s) {
        return s==null||s.isEmpty()?"-":s.getType()+"*"+s.getAmount();
    }
    static String contents(ItemStack[] inv) {
        var out=new StringJoiner(",");
        for(int i=0;i<inv.length;i++)if(inv[i]!=null&&!inv[i].isEmpty())out.add(i+"="+item(inv[i]));
        return out.toString();
    }
    static String info(Player p) {
        var top=p.getOpenInventory().getTopInventory();
        return "world="+p.getWorld().getKey()+" mode="+p.getGameMode()+" hp="+p.getHealth()+
            " limit="+p.getAttribute(Attribute.MAX_HEALTH).getValue()+" absorb="+p.getAbsorptionAmount()+
            " flight="+p.getAllowFlight()+" flying="+p.isFlying()+" speed="+p.getFlySpeed()+" walk="+p.getWalkSpeed()+
            " glow="+p.isGlowing()+" invis="+p.isInvisible()+" god="+p.isInvulnerable()+" gravity="+p.hasGravity()+
            " collision="+p.isCollidable()+" level="+p.getLevel()+" exp="+p.getExp()+
            " selected="+p.getInventory().getHeldItemSlot()+" view="+top.getType()+" cursor="+item(p.getItemOnCursor())+
            " grid="+contents(top.getContents())+" bag="+contents(p.getInventory().getContents());
    }
    static String view(Player p) {
        var top=p.getOpenInventory().getTopInventory();
        var plain=PlainTextComponentSerializer.plainText();
        StringBuilder t=new StringBuilder("size="+top.getSize()+" "+plain.serialize(p.getOpenInventory().title()));
        for(int j=0;j<top.getSize();j++){
            ItemStack s=top.getItem(j);if(s==null||s.isEmpty()||!s.hasItemMeta())continue;
            var name=s.getItemMeta().displayName();if(name==null)continue;
            var text=plain.serialize(name);
            if(!text.isBlank())t.append(" ").append(j).append("=").append(text);
        }
        return t.toString();
    }
    static String at(Location l){
        return l.getWorld().getName()+"/"+l.getBlockX()+"/"+l.getBlockY()+"/"+l.getBlockZ();
    }
    String status(Player p){
        var r=arenas.runtimeForPlayer(p);
        var u=r==null?null:r.arena().getUser(p);
        return "map="+(r==null?"-":r.mapId())+" role="+(u==null?"-":u.getRole())+
            " phase="+(r==null?"-":r.arena().getGameState())+
            " cp="+(u==null||u.getCheckpoint()==null?0:u.getCheckpoint().id())+
            " points="+(u==null?0:u.getRoundPoints())+" deaths="+(u==null?0:u.getDeaths())+
            " lives="+(u==null?0:u.getLives())+" pending="+arenas.hasPendingSnapshot(p)+
            " spot="+at(p.getLocation())+" "+info(p);
    }
    String state(String name){
        var r=arenas.runtimeByMapId(name);
        if (r==null) return "missing";
        var a=r.arena();var s=r.service();
        return a.getGameState()+" seats="+a.getUsers().size()+" queued="+arenas.queuedPlayersForMap(r.mapId())+
            " minimum="+s.requiredPlayersToStartForDisplay()+" max="+arenas.maxPlayers(r.map())+
            " lives="+s.runnerStartLivesForDisplay()+" start="+s.startingTimerForDisplay()+
            " barrier="+s.barrierTimerForDisplay()+" runners="+a.getRunners().size()+
            " deaths="+a.getDeaths().size()+" spectators="+a.getSpectators().size()+
            " elapsed="+a.getElapsedTime()+" remaining="+a.getRemainingTime()+" finished="+a.getFinishedRuns()+
            " ready="+arenas.isMapConfigured(r.map());
    }
    String handle(String[] a) {
        if(a[0].equals("ping"))return "ready";
        if(a[0].equals("departures")){
            if(a.length>1){
                deliveries.clear();travelTicks.clear();staff=0;internal=0;
                countDepartures=!a[1].equals("off");cancelDeparture=a[1].equals("interrupt");
            }
            return "returned="+deliveries.size()+" warps="+deliveries.values().stream().mapToInt(v->v).sum()
                +" frames="+travelTicks.size()+" internal="+internal+" staff="+staff+" ticks="+travelTicks;
        }
        if(a[0].equals("mark") && a[1].matches("[a-z0-9_]{1,25}"))return label=a[1];
        if(a[0].equals("original")) {
            var w=getServer().getWorlds().getFirst();
            return "managed="+arenas.isDeathRunWorld(w)+" autosave="+w.isAutoSave()+
                   " mobs="+w.getGameRuleValue(GameRules.SPAWN_MOBS)+" barrier="+w.getBlockAt(4,-56,3).getType()+
                   " name="+dr.getConfiguration().language().arenaRolesRunnerName+
                   " rooms="+arenas.runtimes().size();
        }
        if(a[0].equals("labboard")) {
            try {
                var f=Entrypoint.class.getDeclaredField("signManager");
                f.setAccessible(true);
                var sm=(pl.mrstudios.deathrun.arena.sign.SignManager)f.get(dr);
                var loc=new Location(getServer().getWorlds().getFirst(),4,-55,3);
                if(a[1].equals("remove"))return "removed="+sm.removeSign(loc);
                return "new="+sm.createAutoJoinSign(loc).id();
            } catch(ReflectiveOperationException err) {throw new IllegalStateException(err);}
        }
        if(a[0].equals("cache")){
            var w=Bukkit.getWorld(new NamespacedKey("sjrun","kite_port_v1"));
            long[] times=Bukkit.getServer().getTickTimes().clone();
            Arrays.sort(times);
            long p95=times[(times.length-1)*95/100],peak=times[times.length-1];
            var tickets=w.getPluginChunkTickets().get(dr);
            int span=0;
            for(int x=-1;x<=0;x++)for(int z=-2;z<=15;z++)if(w.isChunkLoaded(x,z))span++;
            return "span="+span+" chunks="+w.getLoadedChunks().length+" tickets="+(tickets==null?0:tickets.size())+
                " p95="+(p95/1000000.)+" peak="+(peak/1000000.);
        }
        if(a[0].equals("reserve")){
            // Execute a whole burst in a single server tick. Do not advance a participant's state
            // manually. All joins/cancellations use the same public manager as the command.
            long start=System.nanoTime();
            var list=new StringJoiner(",");
            for(int n=1;n<=9;n++) {
                Player p=who(""+n);
                String decision=arenas.joinMap(p,"kite-harbor").name();
                list.add(n+"="+decision);
                if (arenas.hasPendingSnapshot(p) || arenas.runtimeForPlayer(p)!=null)
                    throw new IllegalStateException("mutated during loading");
            }
            var p=who("1");
            var before=dr.deathRunLobbyState(p.getUniqueId());
            String duplicate=arenas.joinMap(p,"kite-harbor").name();
            boolean cancelled=arenas.leaveCurrentMap(p,true);
            var after=dr.deathRunLobbyState(p.getUniqueId());
            return list+" duplicate="+duplicate+" cancelled="+cancelled+" state="+before.get("state")+
                " phase="+before.get("phase")+" seats="+before.get("queued")+" left="+after.get("state")+
                " remaining="+after.get("queued")+" ms="+((System.nanoTime()-start)/1.e6);
        }
        if(a[0].equals("ids")){
            var o=new TreeSet<String>();for(var p:Bukkit.getOnlinePlayers())o.add(p.getName()+"="+p.getEntityId());return String.join(" ",o);
        }
        if(a[0].equals("state"))return state(a.length>1?a[1]:ClassicPlaytestService.MAP_ID);
        if(a[0].equals("kite")) {
            World w=Bukkit.getWorld(new NamespacedKey("sjrun","kite_port_v1"));
            if(w==null)return "absent";
            return "world="+w.getKey()+" uid="+w.getUID()+" ready="+(arenas.runtimeByMapId("kite-harbor")!=null)
                +" managed="+arenas.isDeathRunWorld(w)+" chunks="+w.getLoadedChunks().length
                +" entities="+w.getEntityCount()+" mspt="+getServer().getAverageTickTime();
        }
        if(a[0].equals("kscan"))return scan("kite-harbor",a.length>1);
        if(a[0].equals("scan"))return scan(ClassicPlaytestService.MAP_ID,a.length>1);
        if(a[0].equals("difficulty")) {
            var rt=Objects.requireNonNull(arenas.runtimeByMapId(ClassicPlaytestService.MAP_ID));
            var w=rt.map().arenaWaitingLobbyLocation.getWorld();
            if(!w.getName().equals("deathrun_playtest"))throw new IllegalStateException();
            w.setDifficulty(Difficulty.valueOf(a[1]));
            return w.getName()+"="+w.getDifficulty();
        }
        if(a[0].equals("course")){
            var rt=Objects.requireNonNull(arenas.runtimeByMapId(a[1]));
            var w=rt.map().arenaWaitingLobbyLocation.getWorld();
            return w.getBlockAt(Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4])).getBlockData().getAsString();
        }
        if(a[0].equals("hooks")) {
            return TrapActivationService.mapRuntimeState(a.length>1?a[1]:ClassicPlaytestService.MAP_ID).toString();
        }
        if(a[0].equals("lives")){
            var cfg=dr.getConfiguration().plugin();cfg.arenaRunnerStartLives=Integer.parseInt(a[1]);
            return "lives="+cfg.arenaRunnerStartLives;
        }
        if(a[0].equals("quick")){
            var cfg=dr.getConfiguration().plugin();
            cfg.classicVoteSeconds=6;
            cfg.arenaPreStartingTime=3;
            cfg.arenaStartingTime=3;
            cfg.arenaEndDelay=3;
            cfg.arenaGameTime=82;
            return "short-timers";
        }
        Player p=who(a[1]);
        switch(a[0]){
            case "info":return status(p);
            case "view":return view(p);
            case "bridge":return new TreeMap<>(dr.deathRunLobbyState(p.getUniqueId())).toString();
            case "stats":{
                var stats=dr.getPlayerStatisticsService();
                return "wins="+stats.getWins(p.getUniqueId())+" losses="+stats.getLosses(p.getUniqueId());
            }
            case "visit":{
                World w=Bukkit.getWorld(new NamespacedKey("sjrun","kite_port_v1"));
                if (w==null || arenas.runtimeForPlayer(p)!=null)throw new IllegalStateException();
                return "moved="+p.teleport(new Location(w,.5,105,48.5))+" "+status(p);
            }
            case "hud":return hud(p);
            case "book":{
                var id=p.getUniqueId();
                var keys=new HashSet<>(p.getDiscoveredRecipes());
                if(a.length>2)knownRecipes.put(id,Set.copyOf(keys));
                int n=keys.size();
                keys.removeAll(knownRecipes.get(id));
                return "count="+n+" new="+keys.size()+" names="+keys.stream().limit(5).map(NamespacedKey::getKey).toList();
            }
            case "recall":
                arenas.recoverPlayerToHubIfNeeded(p,false);
                return status(p);
            case "flags":
                p.setInvulnerable(true);p.setGravity(false);p.setCollidable(true);
                return status(p);
            case "health":
                p.setHealth(Double.parseDouble(a[2]));return status(p);
            case "refuse":interfere=Integer.parseInt(a[1]);rule=a[2];return rule;
            case "gear":{
                var helmet=new ItemStack(Material.IRON_HELMET);
                var meta=helmet.getItemMeta();
                meta.addAttributeModifier(Attribute.MAX_HEALTH,new AttributeModifier(
                        new NamespacedKey(this,"labhp"),8.0,AttributeModifier.Operation.ADD_NUMBER,EquipmentSlotGroup.HEAD));
                helmet.setItemMeta(meta);
                p.getInventory().setHelmet(helmet);
                p.getInventory().setItem(9,new ItemStack(Material.AMETHYST_CLUSTER,17));
                return status(p);
            }
            case "contact":{
                if(a.length>2)motion.remove(p.getUniqueId());
                var at=new TrapActivationService(dr,getServer(),dr.getConfiguration()).recentAttribution(p.getUniqueId());
                var v=motion.getOrDefault(p.getUniqueId(),new org.bukkit.util.Vector());
                var slow=p.getPotionEffect(PotionEffectType.SLOWNESS);
                return "marked="+(at==null?0:at.trapIndex()+1)+" vx="+v.getX()+" vy="+v.getY()+" vz="+v.getZ()+
                    " slowed="+(slow==null?0:slow.getAmplifier()+1)+" blasts="+blasts+" "+status(p);
            }
            case "loc":return p.getLocation().toString();
            case "jump":{
                if (arenas.runtimeForPlayer(p)==null && !p.getName().equals("Lab08")) throw new IllegalStateException();
                return "moved="+p.teleport(new Location(p.getWorld(),Double.parseDouble(a[2]),Double.parseDouble(a[3]),
                        Double.parseDouble(a[4]),a.length>5?Float.parseFloat(a[5]):0f,a.length>6?Float.parseFloat(a[6]):0f))+" "+status(p);
            }
            case "hit":p.damage(1);return status(p);
            case "trap":{
                var r=Objects.requireNonNull(arenas.runtimeForPlayer(p));
                var index=new DeathNavigatorService(dr).selectedIndex(p,r);
                var trap=r.map().arenaTraps.get(index);
                var button=trap.getButton();
                return "choice="+(index+1)+" kind="+trap.getClass().getSimpleName()+" button="+at(button)+
                        " range="+button.distance(p.getLocation())+
                        " cooldown="+new TrapActivationService(dr,getServer(),dr.getConfiguration()).cooldownRemainingMillis(r.mapId(),index);
            }
            case "block":return p.getWorld().getBlockAt(Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4])).getBlockData().getAsString();
            case "strafe":{
                var svc=new ClassicStrafeService(dr);
                var t=new StringJoiner(" ");
                for(var d: ClassicStrafeService.Direction.values())t.add(d+"="+svc.remainingMillis(p,d));
                return t.toString();
            }
            case "give":{
                var inv=p.getInventory();inv.clear();
                inv.setItemInOffHand(new ItemStack(Material.HEART_OF_THE_SEA));
                inv.setItem(15,new ItemStack(Material.GOLD_BLOCK,13));
                inv.setBoots(new ItemStack(Material.CHAINMAIL_BOOTS));
                inv.setHeldItemSlot(4);
                p.setLevel(22);p.setExp(.34f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.HEALTH_BOOST,7200,1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,7200,2));
                p.setAbsorptionAmount(6.5);
                return status(p);
            }
            case "cursor":p.setItemOnCursor(new ItemStack(Material.ECHO_SHARD,4));return status(p);
            case "craft":{
                var inv=(CraftingInventory)p.getOpenInventory().getTopInventory();
                var grid=inv.getMatrix();grid[1]=new ItemStack(Material.COPPER_INGOT,5);inv.setMatrix(grid);return status(p);
            }
            case "close":p.closeInventory();return status(p);
            default:throw new IllegalArgumentException(a[0]);
        }
    }
    @Override public boolean onCommand(CommandSender s,Command c,String label,String[] a){
        if(s!=Bukkit.getConsoleSender()||a.length==0)return true;
        String out;
        try {out=handle(a);} catch(RuntimeException e){out="EX "+e.getClass().getSimpleName()+": "+e.getMessage();}
        getLogger().info("DRTEST "+a[0]+" "+out.replace('\n',' ')); return true;
    }
}
