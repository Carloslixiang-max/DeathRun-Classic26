"""Cold reservation burst. This profile exercises both the original load and a reboot."""
from kite import *
from cold import samples

def test(args,files,add):
    configure(args.lab,True,gather=7,seconds=160,overrides="")
    with Trial(args.lab,args.server,files) as t:
        init(t)
        add("first_open",world=t.ask("kite"),timings=next(l[l.index("纸鸢港就绪"):] for l in t.all_log if "纸鸢港就绪" in l))
    (args.lab/".measure").touch()
    with Trial(args.lab,args.server,files) as t:
        init(t)
        add("reopen",world=t.ask("kite"),timings=next(l[l.index("纸鸢港就绪"):] for l in t.all_log if "纸鸢港就绪" in l))
        # Superflat below y=40 is a slime habitat. Players wait for chunk release before joining.
        # Match the protected waiting area only in the disposable lab. Catch deaths BEFORE snapshot.
        t.console("execute in minecraft:overworld run gamerule minecraft:spawn_mobs false","false")
        t.ask("mark setup")
        t.install_clients(9)
        for j in t.clients:t.ask(f"give {j}")
        t.ask("mark idle")
        end=time.monotonic()+120
        while True:
            check(time.monotonic()<end,"idle expiry")
            q=t.ask("cache")
            if "span=0 " in q and "tickets=0 " in q:break
            time.sleep(.91)
        for n in t.clients:t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
        check(not any("was slain" in line for line in t.all_log),"pre-entry death in test lobby")
        t.send(8,"/dr maps",.51)
        t.ask("close 8")
        t.expect("cache","span=0 ","tickets=0 ")
        t.expect("bridge 8","state=IDLE","ready=true")
        add("idle",loads=t.ask("cache"))
        t.ask("mark burst")
        reserve=t.expect("reserve","9=MAP_FULL","duplicate=ALREADY_IN_MAP","cancelled=true","state=WAITING phase=LOADING",
                         "seats=8 left=IDLE remaining=7")
        check(reserve.count("=PREPARING")==8,reserve)
        t.send(2,"/dr leave",.16)
        t.watch("bridge 2","state=IDLE",10)
        for j in (1,2,9):
            t.expect(f"info {j}","mode=SURVIVAL","map=-","pending=false","15=GOLD_BLOCK*13")
        t.watch("bridge 8","state=COUNTDOWN",20)
        t.watch("info 8","map=kite-harbor")
        t.ask("mark gathered")
        seats=t.expect(ROOM,"seats=6 ","queued=0 ")
        for j in (3,4,5,6,7,8):
            t.expect(f"info {j}","mode=ADVENTURE","pending=true","map=kite-harbor")
        add("reservations",result=reserve,after=seats,measured=t.ask("cache"))
        t.watch(ROOM,"PLAYING",20)
        t.watch(ROOM,"barrier=0 ",10)
        t.ask("mark race")
        active=t.expect(ROOM,"runners=5 ","deaths=1 ")
        add("play",after=active,loads=t.expect("cache","span=36 ","tickets=36 "))
        t.ask("mark exit")
        t.raw("dr stop "+COURSE)
        t.watch(ROOM,"seats=0",8)
        for j in t.clients:t.expect(f"info {j}","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13")
        t.ask("mark exit_idle")
        until(lambda:"span=0 " in t.ask("cache"),76,.9,"release after play")
        add("released",report=t.ask("cache"))
if __name__=="__main__":perform(arguments(),test)
