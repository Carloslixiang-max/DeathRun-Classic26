"""Opt-in harbour smoke. Coordinates skip running time, not game checkpoints."""
from friends import *
COURSE="kite-harbor"
ENTER="/dr join "+COURSE
ROOM="state "+COURSE
def init(t):
    end=time.monotonic()+90
    while True:
        for line in t.all_log[-85:]:
            if "纸鸢港未开放" in line:raise AssertionError(line)
        if "ready=true" in t.ask("kite"):break
        if time.monotonic()>end:raise AssertionError("port did not load")
        time.sleep(.41)
    return t.expect(ROOM,"ready=true","max=8","minimum=2")

def queue_kite(t,n=4):
    t.install_clients(n)
    for i in t.clients:t.ask(f"give {i}")
    t.send("*",ENTER,.41)
    waiting=t.watch(ROOM,f"seats={n} ")
    active=t.watch(ROOM,"PLAYING",12)
    status={i:t.ask(f"info {i}") for i in t.clients}
    runners=[i for i,s in status.items() if "role=RUNNER " in s]
    deaths=[i for i,s in status.items() if "role=DEATH " in s]
    check(len(deaths)==(2 if n>6 else 1) and len(runners)+len(deaths)==n,active)
    t.watch(ROOM,"barrier=0 ",12)
    t.expect(f"bridge {runners[0]}","state=PLAYING")
    return runners,deaths,waiting,active

def test(args,files,add):
    configure(args.lab,True)
    with Trial(args.lab,args.server,files) as t:
        waiting=init(t)
        first=t.ask("kite")
        add("ready",waiting=waiting,world=first,open=next((line[line.find("纸鸢港就绪"):] for line in t.all_log if '纸鸢港就绪' in line),""))
        runners,deaths,lobby,game=queue_kite(t,6)
        player=runners[0]
        operator=deaths[0]
        add("launch",queue=lobby,game=game,first=t.ask(f"info {player}"),operator=t.ask(f"info {operator}"))
        t.client(operator).look(90,-15)
        t.use(operator,4,.35)
        loc=t.expect(f"trap {operator}","choice=1 ")
        check(number(loc,"range")<4,loc)
        t.client(operator).look(90,-15)
        t.use(operator,1,.36)
        opened=t.expect(f"block {operator} 0 104 12","air")
        t.watch(f"block {operator} 0 104 12","terracotta",8)
        add("first_control",control=loc,open=opened,closed=t.ask(f"block {operator} 0 104 12"))
        skips=t.expect(f"jump {player} .5 105 82.5","cp=0 ")
        checkpoints=[]
        for c in range(6):
            z=42+40*c
            state=t.expect(f"jump {player} .5 105 {z}.5",f"cp={c+1} ")
            checkpoints.append(state.split(" pending=")[0])
        t.watch(f"info {player}","role=SPECTATOR")
        after=t.ask(ROOM)
        add("gates",skip=skips,checkpoints=checkpoints,room=after)
        t.raw("dr stop kite-harbor")
        t.watch(ROOM,"seats=0 ")
        for n in t.clients:t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
        add("stop",room=t.ask(ROOM),gate=t.expect("course kite-harbor 0 105 5","barrier"))
    old=(args.lab/"plugins/DeathRun/map.yml").read_bytes()
    check(b"kite-harbor" not in old,"virtual map leaked into old map.yml")
    with Trial(args.lab,args.server,files) as t:
        waiting=init(t)
        next_=t.ask("kite")
        check(next_.split(" ready")[0]==first.split(" ready")[0],next_)
        add("restart",room=waiting,world=next_)
    check((args.lab/"plugins/DeathRun/map.yml").read_bytes()==old,"map.yml rewritten")
if __name__=="__main__":perform(arguments(),test)
