"""Two maps, two routes. No jump/teleport commands on runners. Real protocol, computed physics."""
from journey import route, step, math, subprocess
from botany import *

def scenes(jar):
    raw=subprocess.check_output(["java","-cp",str(jar),str(Path(__file__).with_name("SkyIndex.java"))],text=True)
    levels={}
    for line in raw.splitlines():
        if line.startswith("scene "):
            _,key,cells,chunks,palette,warm=line.split()
            levels[key]=(dict(blocks=int(cells),chunks=int(chunks),palette=int(palette),warm=int(warm)),[])
        elif line.startswith("leg "):
            k,x,z,dx,dz=map(int,line.split()[1:])
            data={}
            levels[key][1].append((data,x,z,dx,dz))
        else:
            u,d,y,j=line.split()
            data[int(u),int(d)]=float(y),int(j)
    return levels

def plan(legs,start,fast):
    steps=[];jumps=0;pads=set();gates=[]
    for i,(grid,x,z,dx,dz) in enumerate(legs):
        goal=(0,40 if i==5 else 48)
        part,n,p=route(grid,start if i==0 else (0,0),goal,fast,margin=.302)
        jumps+=n;pads.update(p)
        for u,h,d,ground in part:
            steps.append((x+.5+(u-.5)*dz+(d-.5)*dx,h,z+.5+(d-.5)*dz-(u-.5)*dx,ground))
        gates.append(len(steps))
    check(len(pads)==18,("pads",pads))
    return steps,dict(lane="gold" if fast else "wide",jumps=jumps,pads=len(pads),samples=len(steps),legs=gates)

def test(args,files,add):
    levels=scenes(args.jar)
    configure(args.lab,True,gather=4,lives=3,barrier=5,seconds=180,overrides="frost-bells, orrery")
    with Trial(args.lab,args.server,files) as t:
        for key in NAMES:add(key,state=ready(t,key),**levels[key][0])
        init(t)
        t.install_clients(4)
        for n in t.clients:t.ask(f"give {n}")
        for key in NAMES:
            runners,d,wait=enter(t,key,range(1,5))
            data={};offsets={}
            for i,n in enumerate(runners[:2]):
                p=t.client(n)
                x,y,z=p.pos
                check(y==105,(n,p.pos))
                data[n]=plan(levels[key][1],(math.floor(x),math.floor(z)),bool(i))
                offsets[n]=len(p.events)
                add(key+"_"+str(n),start=p.pos,**data[n][1])
            last=levels[key][1][-1]
            _,x,z,dx,dz=last
            gallery=(x+.5+dx*48,104+(12 if key=="frost-bells" else 2)+4.5,z+.5+dz*48)
            now=time.monotonic()
            for tick in range(max(len(a) for a,s in data.values())):
                for n,(track,stats) in data.items():
                    if tick>=len(track):continue
                    p=t.client(n)
                    changes=[e for e in p.events[offsets[n]:] if e[0]=="position"]
                    if changes:
                        if tick+4>=len(track) and len(changes)==1 and changes[0][1]==gallery:continue
                        raise AssertionError(("position",key,n,tick,track[tick-1],changes[:2],t.ask(f"info {n}")))
                    if tick%7==0 and tick+2<len(track):
                        a=track[tick];b=track[tick+2]
                        p.look(math.degrees(math.atan2(-(b[0]-a[0]),b[2]-a[2])),7)
                    step(p,track[tick])
                time.sleep(max(0,now+(tick+1)/20-time.monotonic()))
            duration=time.monotonic()-now
            complete=t.watch("state "+key,"finished=2 ",6)
            for n in data:
                t.watch(f"info {n}","role=SPECTATOR ",5)
                proof=t.expect(f"info {n}","4=PAPER*1,8=RED_BED*1","cp=6 ","points=64 ","deaths=0 ","lives=13 ")
                changes=[e for e in t.client(n).events[offsets[n]:] if e[0]=="position"]
                check(len(changes)==1 and changes[0][1]==gallery,(gallery,changes[:3]))
                add("finish_"+key+"_"+str(n),state=proof,teleports=changes)
            add("done_"+key,race=complete,elapsed=round(duration,2),cleanup=exitroom(t,key,range(1,5)))
        complaints=[line[:175] for line in t.all_log if re.search("moved too quickly|moved wrongly|floating too long",line,re.I)]
        check(not complaints,complaints[:3])
if __name__=="__main__":perform(arguments(),test)
