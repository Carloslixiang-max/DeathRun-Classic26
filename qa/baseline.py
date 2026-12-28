"""Before/after comparison. Mutations are confined to a disposable lab."""
import time
from rig import *
from loopback import number
JOIN="/dr join classic26-playtest"
def prep(t):
    t.raw("difficulty peaceful")
    t.raw("gamerule minecraft:natural_health_regeneration false")
    t.raw("dr playtest create")
    t.watch("state","ready=true",65)

def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        prep(t)
        add("defaults",room=t.ask("state"))
        t.install_clients(4)
        t.ask("give 1")
        time.sleep(.3)
        before=t.expect("health 1 27.5","hp=27.5","limit=28","absorb=6.5")
        t.send(1,JOIN,.62)
        start=t.expect("info 1","map=classic26-playtest","pending=true")
        t.send(1,"/dr leave",.4)
        after=t.watch("info 1","pending=false")
        add("return",original=before,waiting=start,restored=after)
        for n,key in [(2,"cursor"),(3,"craft")]:
            setup=t.ask(key+" "+str(n))
            t.send(n,JOIN,.55)
            joined=t.ask("info "+str(n))
            if "map=-" not in joined:t.send(n,"/dr leave")
            add("held_"+key,original=setup,attempt=joined,after=t.ask("info "+str(n)))
            if args.fixed:
                marker="cursor=ECHO_SHARD*4" if n==2 else "2=COPPER_INGOT*5"
                check(marker in joined and "map=-" in joined and "pending=false" in joined,joined)
            t.ask("close "+str(n))
        t.raw("op Lab04")
        if args.fixed:
            t.expect("flags 4","god=true gravity=false collision=true")
        t.send(4,JOIN,.62)
        initial=t.ask("info 4")
        t.client(4).held(8);time.sleep(.16);t.client(4).swap();time.sleep(.33)
        swapped=t.ask("info 4")
        t.send(4,"/gamemode creative",.32)
        changed=t.ask("info 4")
        t.send(4,"/dr leave",.42)
        add("operator",waiting=initial,swap=swapped,mode=changed,after=t.ask("info 4"))
        t.raw("deop Lab04")
        if args.fixed:
            check(abs(number(after,"hp")-27.5)<.001 and abs(number(after,"absorb")-6.5)<.001,after)
            check("hp=20.0" in start and "level=0" in start and "absorb=0.0" in start,start)
            check("15=GOLD_BLOCK*13,36=CHAINMAIL_BOOTS*1,40=HEART_OF_THE_SEA*1" in after,after)
            check("god=false gravity=true collision=false" in initial,initial)
            t.expect("info 4","god=true gravity=false collision=true","pending=false")
            check("8=RED_BED" in swapped and "mode=ADVENTURE" in changed,changed)
if __name__=="__main__":perform(arguments(lambda c:c.add_argument("--fixed",action="store_true")),test)
