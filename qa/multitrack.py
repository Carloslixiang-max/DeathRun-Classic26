"""Three simultaneous courses built wholly from the disposable flat-world generator.
No real track or user data required. The two old rule sets are represented by
counts and trap types. All coordinates, layouts and play sequences are lab fixtures.
"""
from copy import deepcopy
from collections import Counter
import yaml
from baseline import *
from friends import configure

A,B,K='classic26-playtest','second-lab','kite-harbor'
W,V='deathrun_playtest','qa_relay'
EXTRA=(18,30,50,74,94,114)
class Plain(yaml.SafeDumper):
    def ignore_aliases(self,data):return True

def read(y):
    return yaml.safe_load(y.read_text(encoding="utf8"))

def find(obj,id):
    m,=[m for m in obj['maps'] if m['id']==id]
    return m

def save(y,data):
    y.write_text(yaml.dump(data,Dumper=Plain,sort_keys=False,allow_unicode=True,width=3000),encoding="utf8")

def bfixture(m):
    # The 17-button synthetic developer track is extended by six test buttons.
    m['teleport-pads']=[]
    for key in ("arena-start-barrier-blocks","arena-start-barrier-restore-materials"):m[key]=m[key][:14]
    traps=m["arena-traps"]
    check(len(traps)==17,len(traps))
    pool={t["class"].split(".")[-1]:deepcopy(t) for t in traps}
    buttons=[t["button"] for t in traps]
    for z in EXTRA:buttons.append(dict(buttons[0],z=float(z)))
    acts=["FireSnake","FireSnake","DropTNT"]+["DisappearingBlocks"]*9+["WallSpawn"]*3+["Flood"]*3+["Arrows"]*3+["FireFloor","Minefield"]
    table=[]
    for n,action in enumerate(acts):
        key="Trap"+action
        base=pool["TrapFireFloor"] if n<3 else pool[key]
        t=deepcopy(base)
        t["button"]=dict(buttons[n])
        t["class"]=t["class"].rsplit(".",1)[0]+"."+key
        z=int(buttons[n]["z"])+1
        if n==2:
            t["locations"]=[dict(buttons[n],x=0.,y=206.,z=36.)]
        elif n<2:
            t["locations"]=[dict(buttons[n],x=float(dx),y=200.,z=float(dz)) for dx in range(-3,4) for dz in range(z,z+8)]
            t["reverse"]=bool(n)
        else:
            # Shorter intervals prevent a test action from mutating a different lane.
            f=t["locations"][0]
            t["locations"]=[dict(f,x=float(dx),z=float(z)) for dx in range(-1,2)]
        table.append(t)
    m["arena-traps"]=table
    gates=m["arena-checkpoints"]
    check(len(gates)==4,len(gates))
    for z in (64,154):
        g=deepcopy(gates[0]);delta=z-int(g["spawn"]["z"])
        for p in g["locations"]+[g["spawn"]]:p["z"]+=delta
        gates.append(g)
    gates.sort(key=lambda p:p["spawn"]["z"])
    for i,g in enumerate(gates,1):g.update(id=i,name=f"Relay {i}")
    m["arena-finish-checkpoint-id"]=6
    m["arena-checkpoint-points"]=[3,5,7,9,11,13]
    return dict(Counter(acts))

def make(args,files,add):
    home=args.lab/"plugins/DeathRun"
    y=home/"map.yml"
    with Trial(args.lab,args.server,files) as t:
        prep(t)
        t.expect("state","ready=true","minimum=11 max=22")
    dims=args.lab/"lab_primary/dimensions/minecraft"
    check(not (dims/V).exists() and (dims/W/"region").is_dir(),"isolated dimension")
    # Rename this brand new lab world while the isolated server is down.
    (dims/W).rename(dims/V)
    old=read(y)
    find(old,A).update(id=B,name="Relay fixture")
    save(y,old)
    y.write_text(y.read_text().replace(W,V))
    with Trial(args.lab,args.server,files) as t:
        t.expect("state "+B,"ready=true")
        prep(t)
        t.expect("state "+A,"ready=true")
        t.raw(f"execute in minecraft:{V} run forceload add 0 0 15 127")
        time.sleep(.75)
        for z in EXTRA:
            t.ask(f"course {B} 8 203 {z}")
            t.raw(f"execute in minecraft:{V} run setblock 8 203 {z} minecraft:polished_blackstone")
            t.raw(f"execute in minecraft:{V} run setblock 8 204 {z} minecraft:stone_button[face=floor,facing=north]")
            t.watch(f"course {B} 8 204 {z}","stone_button",5)
        t.raw(f"execute in minecraft:{V} run setblock 0 206 36 minecraft:chiseled_copper")
        t.watch(f"course {B} 0 206 36","chiseled_copper",6)
        t.raw(f"execute in minecraft:{V} run forceload remove 0 0 15 127")
        t.console("save-all flush","Saved the game",35)
    data=read(y)
    a,b=find(data,A),find(data,B)
    check(a["world"]==W and b["world"]==V,"two local rooms")
    a["teleport-pads"]=[]
    a["arena-traps"]=[a["arena-traps"][k] for k in (0,1,3)]
    a["arena-checkpoints"]=a["arena-checkpoints"][:3]
    a["arena-finish-checkpoint-id"]=3
    a["arena-checkpoint-points"]=[3,7,10]
    table=bfixture(b)
    save(y,data)
    configure(args.lab,harbor=True,minimum=2,lives=10,seconds=240,gather=20,barrier=5,overrides=A+", "+B)
    add("fixtures",synthetic=True,button_counts=[len(m["arena-traps"]) for m in (a,b)],checkpoints=[3,6],second=table,worlds=[W,V])

def all_clear(t,who):
    checks=[t.expect(f"info {i}","mode=SURVIVAL","world=minecraft:overworld","pending=false","15=GOLD_BLOCK*13","40=HEART_OF_THE_SEA*1","level=22") for i in who]
    for s in checks:
        check(s.endswith("cursor=- grid= bag=15=GOLD_BLOCK*13,36=CHAINMAIL_BOOTS*1,40=HEART_OF_THE_SEA*1"),s)
    return checks

def test(args,files,add):
    make(args,files,add)
    with Trial(args.lab,args.server,files) as t:
        t.raw("difficulty peaceful")
        t.raw("gamerule minecraft:natural_health_regeneration false")
        t.watch("kite","ready=true",120)
        rooms={A:(1,2),B:(3,4),K:(5,6)}
        default={k:t.expect("state "+k,"ready=true","minimum=2 max=8","lives=10") for k in rooms}
        add("all_registered",state=default)
        t.install_clients(6)
        for n in t.clients:t.ask(f"give {n}")
        t.open(3,"/dr join lobby")
        menu=t.expect("view 3","size=9","0=","1=","2=")
        t.back(3)
        for k,group in rooms.items():t.send(group[0],"/dr join "+k,.14)
        for k,(n,_) in rooms.items():t.watch(f"info {n}","map="+k+" ",30)
        first=[t.expect(f"bridge {n}","state=WAITING","map="+k,"queued=1") for k,(n,_) in rooms.items()]
        t.send(3,"/dr join "+A,.24)
        still=t.expect("bridge 3","map="+B,"queued=1")
        t.expect("state "+A,"seats=1")
        add("one_each",menu=menu,first=first,cross_entry=still)
        for k,group in rooms.items():t.send(group[1],"/dr join "+k,.13)
        for k in rooms:t.watch("state "+k,"barrier=0 runners=1 deaths=1",42)
        active={k:t.expect("state "+k,"PLAYING","seats=2","barrier=0 ","runners=1 deaths=1 ") for k in rooms}
        roles={i:t.expect(f"info {i}","map="+k+" ","pending=true") for k,pair in rooms.items() for i in pair}
        d,=[i for i in rooms[B] if "role=DEATH " in roles[i]]
        add("simultaneous",rooms=active,operator=d)
        def block(key,z):
            return t.ask(f"course {key} 0 200 {z}")
        def begin(which,kind):
            if which>1:t.use(d,8,.26)
            t.expect(f"trap {d}",f"choice={which} ","kind=Trap"+kind)
            t.use(d,4,.22)
            check(number(t.ask(f"trap {d}"),"range")<4,"wrong button")
            t.use(d,1,.046)
        original={z:block(B,z) for z in range(15,35)}
        for index,start in [(1,15),(2,27)]:
            low,high=(start,start+7) if index==1 else (start+7,start)
            check("magma" not in original[low] and "magma" not in original[high],"old damage")
            begin(index,"FireSnake")
            first=t.watch(f"course {B} 0 200 {low}","magma_block",2)
            check(block(B,high)==original[high],"both ends ignited")
            check("magma_block" not in block(A,low),"interfered with first room")
            last=t.watch(f"course {B} 0 200 {high}","magma_block",4)
            check(block(B,low)==original[low],"wave never moved")
            check(number(t.ask(f"trap {d}"),"cooldown")>0,"no cooldown")
            add(f"fire_{index}",head=low,tail=high,first=first,last=last,origin_restored=True)
        begin(3,"DropTNT")
        seen=t.console("execute in minecraft:"+V+" positioned 0 205 36 if entity @e[type=minecraft:tnt,distance=..16]","Test passed",3)
        check(number(t.ask(f"trap {d}"),"cooldown")>0,"TNT not active")
        anchor=t.expect(f"course {B} 0 206 36","chiseled_copper")
        check("Test passed. Count: 1" in seen,seen)
        add("primed",tnt=True,anchor=anchor)
        t.raw("dr stop "+B)
        t.console("execute in minecraft:"+V+" positioned 0 205 36 unless entity @e[type=minecraft:tnt,distance=..16]","Test passed",3)
        t.watch("state "+B,"seats=0 ",8)
        all_clear(t,rooms[B])
        check(not re.search("=[1-9]",t.ask("hooks "+B)),t.ask("hooks "+B))
        for z,material in original.items():
            after=block(B,z)
            check(after==material,(z,material,after))
        t.expect(f"course {B} 0 206 36","chiseled_copper")
        unaffected=[t.expect("state "+k,"PLAYING","seats=2") for k in [A,K]]
        t.console("execute in minecraft:"+V+" positioned 0 205 36 unless entity @e[type=minecraft:tnt,distance=..16]","Test passed",4)
        add("isolated_stop",remaining=unaffected,fire_clear=True,anchor_unchanged=True,tnt_absent=True)
        for k in (A,K):
            t.raw("dr stop "+k)
            t.watch("state "+k,"seats=0 ",8)
        checks=all_clear(t,t.clients)
        for i in t.clients:t.expect("bridge "+str(i),"state=IDLE")
        add("returned",count=len(checks),kits_unique=True,bridges_idle=True)
if __name__=="__main__":perform(arguments(),test)
