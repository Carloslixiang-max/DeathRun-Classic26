"""Physical button and recall packets, cross-world isolation and active effects rollback."""
from kite import *
from loopback import number
NAMES={"frost-bells":"霜钟天梯","orrery":"星盘花园"}

def ready(t,key):
    end=time.monotonic()+220
    while time.monotonic()<end:
        issue=[l for l in t.all_log if NAMES[key]+" 未开放" in l]
        check(not issue,issue[:2])
        if any(NAMES[key]+"就绪" in l for l in t.all_log):
            return t.expect("state "+key,"ready=true","max=8","minimum=2")
        time.sleep(.22)
    raise AssertionError(key+" loading timeout")

def enter(t,key,team):
    room="state "+key
    t.send(team,"/dr join "+key,.4)
    wait=t.watch(room,f"seats={len(team)} ",20)
    t.watch(room,"PLAYING",16)
    state={n:t.ask(f"info {n}") for n in team}
    runners=[n for n,s in state.items() if "role=RUNNER " in s]
    deaths=[n for n,s in state.items() if "role=DEATH " in s]
    check(len(deaths)==1 and len(runners)==len(team)-1,state)
    t.watch(room,"barrier=0 ",12)
    for n in team:t.expect(f"bridge {n}","state=PLAYING","map="+key)
    return runners,deaths[0],wait

def exitroom(t,key,team):
    t.raw("dr stop "+key)
    t.watch("state "+key,"seats=0 ",15)
    time.sleep(.58)
    for n in team:
        t.expect(f"info {n}","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13")
        t.expect(f"bridge {n}","state=IDLE")
    clear=t.ask("hooks "+key)
    check(not re.search(r'=[1-9]',clear),clear)
    return clear

def test(args,files,add):
    configure(args.lab,True,gather=4,lives=4,barrier=3,seconds=180,overrides="frost-bells, orrery")
    with Trial(args.lab,args.server,files) as t:
        for key in NAMES:add(key,state=ready(t,key))
        init(t)
        # Bots from the first party wait in the origin world during the other
        # trial. Represent the protected hub, including between the two starts.
        t.console("execute in minecraft:overworld run gamerule minecraft:spawn_mobs false","false")
        t.install_clients(6)
        for n in t.clients:t.ask(f"give {n}")
        for j,key in enumerate(NAMES):
            team=range(j*3+1,j*3+4)
            runners,d,wait=enter(t,key,team)
            add("on_"+key,d=d,runners=runners,wait=wait)
            runner=runners[0]
            t.ask(f"jump {runner} .5 101 20")
            result=t.watch(f"info {runner}","deaths=1 ",6)
            check("lives=3 " in result and "cp=0 " in result,result)
            add("fall_"+key,runner=result)
            for i in range(1,13):
                if i>1:t.use(d,8,.26)
                selected=t.watch(f"trap {d}",f"choice={i} ",5)
                check("cooldown=0" in selected,selected)
                t.use(d,4,.30)
                def arrived():
                    state=t.expect(f"trap {d}",f"choice={i} ","cooldown=0")
                    return state if number(state,"range")<3.4 else False
                trap=until(arrived,5,.10,"control landing")
                x,y,z=map(int,trap.split("button=")[-1].split()[0].split("/")[-3:])
                t.expect(f"block {d} {x} {y} {z}","minecraft:stone_button")
                p=t.client(d)
                p.held((0,2,8,4)[i%4])
                time.sleep(.17)
                p.useon(x,y,z,1)
                time.sleep(.32)
                def fired():
                    state=t.expect(f"trap {d}",f"choice={i} ")
                    return state if number(state,"cooldown")>0 else False
                after=until(fired,5,.1,"cooldown activation")
                add(key+"_"+str(i),trigger=after)
            add("released_"+key,count=len(team),hooks=exitroom(t,key,team))
            t.expect(ROOM,"seats=0 ","ready=true")
        for n in range(1,7):
            t.expect(f"info {n}","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13")
        t.send(range(1,4),"/dr join frost-bells",.2)
        t.send(range(4,7),"/dr join orrery",.2)
        for key in NAMES:t.watch("state "+key,"PLAYING",24)
        both=[t.expect("state "+key,"seats=3 ","PLAYING") for key in NAMES]
        exitroom(t,"frost-bells",range(1,4))
        other=t.expect("state orrery","seats=3 ","PLAYING")
        exitroom(t,"orrery",range(4,7))
        add("both",active=both,survivor=other,restored=6)
        # The played record belongs to a start, never to the menu or a stopped gather.
        t.ask("quick")
        history=args.lab/"plugins/DeathRun/started-courses.txt"
        check(set(history.read_text().splitlines())==set(NAMES),"start history")
        def vote(slots,winner):
            for n,slot in enumerate(slots,1):
                t.open(n,"/dr vote")
                menu=t.expect(f"view {n}","size=27","16=自动轮换","=纸鸢港","=霜钟天梯","=星盘花园")
                if slot in NAMES:slot=int(re.search(r"(\d+)="+NAMES[slot],menu)[1])
                t.click(n,slot,.25)
                t.watch(f"bridge {n}","state=VOTING")
            joined=t.watch("state "+winner,"seats=2 ",26)
            for n in (1,2):t.expect(f"bridge {n}","map="+winner)
            t.watch("state "+winner,"PLAYING",15)
            t.watch("state "+winner,"barrier=0 ",12)
            started=history.read_text().splitlines()
            check(started[-1]==winner,(winner,started))
            exitroom(t,winner,range(1,3))
            return dict(menu=menu,room=joined,order=started)
        add("auto_rotate",**vote([16,16],"kite-harbor"))
        oldest=history.read_text().splitlines()[0]
        add("two_way_tie",**vote(list(NAMES),oldest))
        add("one_vote",**vote([16,oldest],oldest))
if __name__=="__main__":perform(arguments(),test)
