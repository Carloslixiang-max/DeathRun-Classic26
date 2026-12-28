"""Measure cold first join and following match. No forcing the world to stay loaded."""
from kite import *
def samples(t,secs):
    end=time.monotonic()+secs
    hits=[]
    while time.monotonic()<end:
        hits.append(t.ask("cache"))
        time.sleep(.53)
    return dict(p95=max(round(number(line,"p95"),3) for line in hits),
                peak=max(round(number(line,"peak"),3) for line in hits),last=hits[-1])
def test(args,files,add):
    configure(args.lab,True,lives=8,seconds=131,overrides="")
    (args.lab/".measure").touch()
    with Trial(args.lab,args.server,files) as t:
        init(t)
        # Superflat below y=40 is a slime habitat. Players wait for chunk release before joining.
        # Match the protected waiting area only in the disposable lab. Catch deaths BEFORE snapshot.
        t.console("execute in minecraft:overworld run gamerule minecraft:spawn_mobs false","false")
        t.ask("mark setup")
        t.install_clients(4)
        for n in t.clients:t.ask(f"give {n}")
        warm=t.ask("cache")
        add("hot",summary=warm)
        # Match remains open while only the main world is populated.
        t.ask("mark idle")
        start=time.monotonic()
        deadline=start+158
        nextReport=start
        while True:
            now=time.monotonic()
            status=t.ask("cache")
            if now>=nextReport:
                print(round(now-start,1),"idle",status,flush=True)
                nextReport+=20
            if number(status,"tickets")==0 and number(status,"span")<=4:break
            if now>=deadline:raise AssertionError(("track never released",status))
            time.sleep(1.25)
        idle=samples(t,5)
        b=t.expect("bridge 1","state=IDLE","ready=true")
        before=t.ask("cache")
        check(number(before,"span")<=4,before)
        add("cold",seconds=round(time.monotonic()-start,2),idle=idle,query=b,queried=before)
        for n in t.clients:t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
        check(not any("was slain" in line for line in t.all_log),"pre-entry death in test lobby")
        for name in ("first","repeat"):
            t.ask("mark "+name)
            stamp=time.monotonic()
            t.send(1,ENTER,.015)
            t.watch("info 1","map=kite-harbor",10)
            latency=round(1000*(time.monotonic()-stamp),2)
            peek=samples(t,2)
            t.ask("mark queue_"+name)
            t.send((2,3,4),ENTER,.38)
            # Ask the lobby API rather than isMapConfigured, which itself touches the buttons.
            t.watch("bridge 2","state=PLAYING",17)
            t.watch(ROOM,"barrier=0 ",10)
            status=t.expect(ROOM,"seats=4 ","deaths=1 ","runners=3 ")
            t.ask("mark gameplay_"+name)
            after=samples(t,1.3)
            t.ask("mark closing_"+name)
            t.raw("dr stop "+COURSE)
            t.watch(ROOM,"seats=0 ",8)
            for k in t.clients:t.expect(f"info {k}","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
            add(name,joinToPollMs=latency,joined=peek,play=after,roles=status)
            time.sleep(1)
if __name__=="__main__":perform(arguments(),test)
