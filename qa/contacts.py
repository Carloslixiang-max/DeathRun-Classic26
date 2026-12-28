"""Exercise the effects on a stationary target, a second moving runner and a distant control."""
from harbor import *
CENTRES=(0,-1,-2,2,2,-2,-2,1,2,-2,-2,0)

def contact(t,r):
    s=t.ask(f"contact {r}")
    return s.split(" pending=")[0]

def test(args,files,add):
    configure(args.lab,True,seconds=160,lives=18,overrides="")
    failures=[]
    with Trial(args.lab,args.server,files) as t:
        init(t)
        t.ask("kscan store")
        runners,ds,_,_=queue_kite(t,4)
        a,b,c=runners
        d=ds[0]
        for i,(x,z) in enumerate(zip(CENTRES,BUTTONS),1):
            if i>1:
                # No synthetic camera turns for the navigator. The default view must work.
                t.use(d,8,.18)
                t.use(d,4,.27)
            t.expect(f"info {d}",f"/13/109/{z} ","4=ECHO_SHARD*1")
            t.expect(f"trap {d}",f"choice={i} ","cooldown=0")
            t.expect(f"jump {a} {x+.5} 105 {z+1.5}","moved=true")
            t.expect(f"jump {b} {x+.5} 105 {z-.6}","moved=true")
            t.ask(f"contact {a} reset")
            t.ask(f"contact {b} reset")
            beforeA=number(t.ask(f"info {a}"),"deaths")
            beforeB=number(t.ask(f"info {b}"),"deaths")
            t.use(d,1,.108)
            # B enters from just before the device. A remains still throughout activation.
            p=t.client(b)
            for dZ in (-.34,-.08,.18,.43):
                p.move(x+.5,105,z+dZ)
                time.sleep(.05)
            t.expect(f"trap {d}",f"choice={i} ")
            if i in (1,5,12):
                material=t.ask(f"block {a} {x} 104 {z+1}")
                # A protocol actor has no client gravity. Submit a short fall through the actual void.
                for y in (104.92,104.76,104.53,104.22,103.85,103.41):
                    for n,at in ((a,z+1.5),(b,z+.43)):t.client(n).move(x+.5,y,at)
                    time.sleep(.05)
                if material!="minecraft:air":failures.append((i,"floor",material))
            time.sleep(.35 if i!=11 else 1.12)
            hit1=contact(t,a);hit2=contact(t,b);safe=contact(t,c)
            check(number(safe,"deaths")==0 and number(safe,"marked")==0,safe)
            lost=(int(number(hit1,"deaths")-beforeA),int(number(hit2,"deaths")-beforeB))
            expected=(0,0) if i in (2,4,10) else (1,1)
            if lost!=expected: failures.append((i,"deaths",lost))
            for which,value in enumerate((hit1,hit2)):
                if i==4 and number(value,"vy")<1:failures.append((i,"launch",which))
                if i==2 and number(value,"vx")>-.75:failures.append((i,"push",which))
                if i==10 and number(value,"slowed")<4:failures.append((i,"sand",which))
                if number(value,"marked")!=i:failures.append((i,"attribution",which))
            add(f"device_{i:02}",standing=hit1,moving=hit2,lost=lost,far=number(safe,"deaths"),failures=list(failures))
        t.raw("dr stop "+COURSE)
        t.watch(ROOM,"seats=0 ",10)
        for n in t.clients:t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
        t.expect("kscan","diff=0 ","entities={}")
        check(not failures,failures)
if __name__=="__main__":perform(arguments(),test)
