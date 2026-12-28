package pl.mrstudios.deathrun.harbor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.api.arena.user.enums.Role;
import pl.mrstudios.deathrun.arena.Arena;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.ArenaServiceRunnable;
import pl.mrstudios.deathrun.classic.death.DeathNavigatorService;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import pl.mrstudios.deathrun.config.Configuration;

import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.format.TextColor.color;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.*;

/** Small, role-specific scoreboard. Uses plain components for live numbers and labels. */
public final class KiteHud {
    private static final TextColor TEA=color(0x64efc7), INK=color(0xb3cacf), WHITE=color(0xfff9ed),
            AMBER=color(0xffd06d), ROSE=color(0xff958a);
    public static final Component TITLE=text("纸鸢港", AMBER).decorate(TextDecoration.BOLD)
            .append(text("  /  ",INK).decoration(TextDecoration.BOLD,false))
            .append(text("死神跑酷",WHITE).decoration(TextDecoration.BOLD,false));

    private final SkyPath course;
    private final String mapId;
    public static Component title(String id){
        SkyPath c=SkyPath.byId(id);
        if(c==null)return TITLE;
        return text(c.title,c==SkyPath.BELLS?color(0x92dcff):color(0xffd276)).decorate(TextDecoration.BOLD)
                .append(text("  /  ",INK).decoration(TextDecoration.BOLD,false))
                .append(text("死神跑酷",WHITE).decoration(TextDecoration.BOLD,false));
    }
    private final Arena arena;
    private final ArenaManager rooms;
    private final ArenaServiceRunnable service;
    private final DeathNavigatorService navigator;
    private final TrapActivationService traps;

    public KiteHud(Arena arena, ArenaManager rooms, ArenaServiceRunnable service, Plugin plugin, Configuration cfg,String id) {
        this.mapId=id;
        this.course=SkyPath.byId(id);
        this.arena=arena;
        this.rooms=rooms;
        this.service=service;
        this.navigator=new DeathNavigatorService(plugin);
        this.traps=new TrapActivationService(plugin,plugin.getServer(),cfg);
    }

    public static String clock(int amount) {
        int n=Math.max(0,amount);
        return (n<600?"0":"")+n/60+":"+(n%60<10?"0":"")+n%60;
    }

    private static Component line(String left, Object value, TextColor color) {
        return text(" "+left+"  ",INK).append(text(String.valueOf(value),color));
    }
    private static Component hint(String t) { return text(" "+t,WHITE); }

    public void attach() {
        int count=arena.getGameState()==PLAYING ? 9 : 8;
        for(int i=0;i<count;i++) {
            final int row=i;
            arena.getSidebar().addUpdatableLine(p -> {
                var user=arena.getUser(p);
                if (user==null) return Component.empty();
                return switch(arena.getGameState()) {
                    case WAITING, STARTING -> lobby(row);
                    case PLAYING -> race(p,user,row);
                    default -> Component.empty();
                };
            });
        }
    }

    private Component lobby(int row) {
        return switch(row) {
            case 0 -> text("  •  "+(course==null?"海港灯会":course.festival)+"  •  ",AMBER);
            case 1 -> line("到场",arena.getUsers().size()+" / 8",WHITE);
            case 2 -> arena.getGameState()==WAITING ?
                    line("开场",service.requiredPlayersToStartForDisplay()+" 人起",TEA) :
                    line("出发",service.startingTimerForDisplay()+" 秒",TEA);
            case 3 -> text(" ");
            case 4 -> line("跑者","闯过六道门",TEA);
            case 5 -> line("死神","操控机关",ROSE);
            case 6 -> line("本版源码", "/dr source", TEA);
            case 7 -> text(" 右键红床退出",INK);
            default -> Component.empty();
        };
    }

    private Component race(Player p,IUser u,int row) {
        int cleared=u.getCheckpoint()==null?0:Math.clamp(u.getCheckpoint().id(),0,KiteRoute.GATES.length);
        int barrier=service.barrierTimerForDisplay();
        int left=arena.getRemainingTime();
        return switch(row) {
            case 0 -> barrier>0 ? line("开闸",barrier+" 秒",AMBER) :
                    line("剩余",clock(left),left<=30 ? ROSE:WHITE);
            case 1 -> line("在跑",arena.getRunners().stream().filter(r->!r.isEliminated()).count()
                    +"   完赛 "+arena.getFinishedRuns(),WHITE);
            case 2 -> text(" ");
            case 3 -> switch (u.getRole()) {
                case DEATH -> text(" 死神   /   机关台",ROSE);
                case RUNNER -> text(" 跑者   /   "+cleared+" / 6 门",TEA);
                default -> text(u.isEliminated()?" 观战   /   出局":" 观战   /   已完赛",AMBER);
            };
            case 4,5 -> u.getRole()==Role.DEATH ? death(p,row) : results(u,cleared,row);
            case 6 -> text("  ");
            case 7 -> switch(u.getRole()) {
                case DEATH -> hint("1 上一个   9 下一个");
                case RUNNER -> hint("4 左冲   5 后撤   6 右冲");
                default -> line("分数",u.getRoundPoints(),AMBER);
            };
            case 8 -> switch(u.getRole()) {
                case DEATH -> text(" 5 传送   烈焰粉触发",INK);
                case RUNNER -> text(" 金台近路   宽台稳走",AMBER);
                default -> text(" 右键红床退出",INK);
            };
            default -> Component.empty();
        };
    }

    private Component death(Player p,int row) {
        var runtime=rooms.runtimeByMapId(mapId);
        if (runtime==null) return Component.empty();
        int index=navigator.selectedIndex(p,runtime);
        if (index<0) return Component.empty();
        if (row==4) return line((index+1)+" / 12",course==null?KiteRoute.trapName(index):course.tools.get(index),WHITE);
        long cooldown=(traps.cooldownRemainingMillis(mapId,index)+999)/1000;
        if (service.barrierTimerForDisplay()>0) return line("状态","等待开闸",INK);
        return cooldown==0 ? line("状态","就绪",TEA) : line("冷却",cooldown+" 秒",AMBER);
    }

    private Component results(IUser u,int cleared,int row) {
        if (row==4) return line("命数",u.getLives()+"   阵亡 "+u.getDeaths(),WHITE);
        if (u.getRole()!=Role.RUNNER || cleared>=KiteRoute.GATES.length)
            return line("通过",cleared+" / 6 道门",TEA);
        return line(cleared==5?"终点":"下一门",course==null?KiteRoute.GATES[cleared]:course.names.get(cleared),TEA);
    }

    /** A temporary souvenir, never allocated a primary-world filled-map id. */
    public static void postcard(Player player,int position,int measure) {
        var inv=player.getInventory();
        if (inv.getItem(4)!=null) return;
        var item=new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER);
        var m=item.getItemMeta();
        boolean win=position>0;
        var c=SkyCourse.of(player.getWorld());
        String site=c==null?"纸鸢港":c.title;
        m.displayName(text(win ? site+"  ·  第 "+position+" 名" : site+"  ·  观赛笺",
                win?AMBER:TEA).decoration(TextDecoration.ITALIC,false));
        m.lore(java.util.List.of(
                text((c==null?"海港灯会":c.festival)+"   /   死神跑酷",TEA).decoration(TextDecoration.ITALIC,false),
                text(win ? "六门全过    "+clock(measure) : "本场阵亡    "+measure+" 次",WHITE)
                        .decoration(TextDecoration.ITALIC,false),
                text("离场时收回",INK).decoration(TextDecoration.ITALIC,false)));
        m.setEnchantmentGlintOverride(position==1);
        item.setItemMeta(m);
        inv.setItem(4,item);
        inv.setHeldItemSlot(4);
    }

    public static void brief(Player player,Role role,int lives) {
        var c=SkyCourse.of(player.getWorld());
        if(c!=null && role==Role.RUNNER)player.sendMessage(text(c.title+"  ",AMBER).append(text(
            c==SkyPath.BELLS?"雪阶要起跳，冰道转弯前留好距离。":"沿发光的箭头转弯，金边小径可以抄近路。",WHITE)));
        if (role==Role.DEATH) {
            player.sendMessage(text("死神  ",ROSE).append(text("在高台看准跑者，点金座上的按钮。",WHITE)));
            player.sendMessage(text("对空右键  ",AMBER).append(text("箭头切换，回响碎片传送，烈焰粉触发。",WHITE)));
        } else if (role==Role.RUNNER) {
            player.sendMessage(text("跑者  ",TEA).append(text("依次穿过六道门。起步 "+lives+" 命，前五道门各加 2 命。",WHITE)));
            player.sendMessage(text("黄黑警戒带  ",AMBER).append(text("当心机关。对空右键使用 4、5、6 格的冲刺。",WHITE)));
        }
    }
}
