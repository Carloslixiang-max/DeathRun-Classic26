"""Harbour surge. Test block-height separation, landing, moving, spectator role and attribution."""
from journey import step,arc
from contacts import *
def advance(t,d,i):
    for k in range(1,i):
        t.use(d,8,.165);t.use(d,4,.215)
        t.expect(f"trap {d}",f"choice={k+1} ")
def test(args,files,add):
    configure(args.lab,True,lives=1,seconds=100,overrides="")
    with Trial(args.lab,args.server,files) as t:
        init(t)
        t.ask("kscan store")
        runners,ops,_,_=queue_kite(t,6)
        a,b,c,e,f=runners
        d=ops[0]
        advance(t,d,6)
        t.expect(f"trap {d}","choice=6 ","cooldown=0")
        # At tick 6 of a normal jump, feet clear the top of the rising water.
        heights=arc(0)
        n=heights.index(max(heights))+1
        peak=105+max(heights)
        t.ask(f"jump {a} -1.5 {peak} 114.3")
        t.ask(f"jump {b} -3.5 {peak} 112.2")
        t.ask(f"jump {c} -2.5 105 112.2")
        t.ask(f"jump {e} -4.5 105 115.03")
        t.use(d,1,.15)
        t.expect(f"block {d} -2 105 114","water")
        for j in (a,b,e,f):
            t.expect(f"contact {j}","marked=0 ","deaths=0 ","lives=1 ","role=RUNNER")
        wet=t.expect(f"contact {c}","marked=6 ","role=SPECTATOR ","lives=0 ","deaths=1 ")
        add("peak",feet=peak,waterSpace=wet.split(" pending=")[0])
        # A lands on the far platform. B comes down in a water cell. Both are moving.
        above=True
        for k,h in enumerate(heights[n:],1):
            step(t.client(a),(-1.5,105+h,114.3+k*.238,h==0))
            if above:
                step(t.client(b),(-3.5,105+h,112.2+k*.196,False))
                above=h>=1 # No stale movement packets after the checkpoint teleport.
            time.sleep(.05)
        time.sleep(.32)
        dry=t.expect(f"contact {a}","deaths=0 ","marked=0 ","role=RUNNER","/105/115 ")
        hit=t.expect(f"contact {b}","deaths=1 ","marked=6 ","role=SPECTATOR ","lives=0 ")
        add("land",platform=dry.split(" pending=")[0],pool=hit.split(" pending=")[0])
        # Spectators may view from the same spot without contributing a hit.
        t.ask(f"jump {b} -1.5 105 112.5")
        time.sleep(1.1)
        step(t.client(b),(-1.4,105,112.7,False))
        time.sleep(.2)
        t.expect(f"contact {b}","deaths=1 ","role=SPECTATOR ","lives=0 ")
        t.expect(f"contact {e}","marked=0 ","deaths=0 ","lives=1 ")
        t.watch(f"block {d} -2 105 114","air",6)
        t.ask(f"jump {e} -4.5 105 113.5")
        t.client(e).move(-4.5,105,113.28)
        time.sleep(.15)
        t.expect(f"contact {e}","deaths=0 ","lives=1 ")
        t.expect(f"contact {f}","deaths=0 ","lives=1 ")
        summary=t.expect(ROOM,"runners=3 ","spectators=2 ")
        add("expired",players=summary)
        t.raw("dr stop "+COURSE)
        t.watch(ROOM,"seats=0 ",10)
        for j in t.clients:t.expect(f"info {j}","pending=false","15=GOLD_BLOCK*13","flight=false","mode=SURVIVAL")
        scan=t.watch("kscan","entities={}",4)
        check("diff=0 " in scan,scan)
        add("clean",scan=scan)
if __name__=="__main__":perform(arguments(),test)
