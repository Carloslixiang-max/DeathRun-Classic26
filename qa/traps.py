"""Activate one of each of the 17 existing fixtures using hotbar input. Compare each material after reset."""
from race import *
from loopback import until
def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        waiting=queue(t)
        difficulty="NORMAL" if args.normal else "PEACEFUL"
        calibration=t.expect("difficulty "+difficulty,"deathrun_playtest="+difficulty)
        start=t.expect("scan store","cells=55965 ","diff=0 ")
        r,ds,initial,_=launch(t)
        d=ds[0];t.watch("state","barrier=0",11)
        t.expect("course classic26-playtest 0 201 5","air")
        for i in range(1,18):
            if i>1:t.use(d,8,.18)
            selected=t.watch(f"trap {d}",f"choice={i} ")
            t.use(d,4,.22)
            # Do not send another action on lag. Require the same selection, a true
            # arrival and then a fresh cooldown before moving to the next control.
            def arrived():
                state=t.expect(f"trap {d}",f"choice={i} ","cooldown=0")
                return state if number(state,"range")<3 else False
            landing=until(arrived,5,.10,"arrival for "+str(i))
            t.use(d,1,.2)
            def fired():
                state=t.expect(f"trap {d}",f"choice={i} ")
                return state if number(state,"cooldown")>0 else False
            trigger=until(fired,5,.10,"activation for "+str(i))
            hooks=t.ask("hooks")
            if i==8:
                live=t.ask("scan")
                check(("GIANT=1" if args.normal else "BLOCK_DISPLAY=30") in live,live)
                add("guardian",world=calibration,active=live)
            add(f"trap_{i:02}",select=selected,landing=landing,after=trigger,hooks=hooks)
        before=t.ask("scan")
        t.raw("dr stop classic26-playtest")
        t.watch("state","seats=0",9)
        t.expect("course classic26-playtest 0 201 5","barrier")
        time.sleep(1.5)
        cleared=t.ask("scan")
        hooks=t.ask("hooks")
        add("cleanup",original=start,before=before,restored=cleared,hooks=hooks)
        check("diff=0 " in cleared and "entities={}" in cleared,cleared)
        check(not re.search("=[1-9]",hooks),hooks)
        for n in t.clients:t.expect(f"info {n}","mode=SURVIVAL","pending=false","15=GOLD_BLOCK*13")
if __name__=="__main__":perform(arguments(lambda c:c.add_argument("--normal",action="store_true")),test)
