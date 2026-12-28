"""Paper collision and ordered checkpoints at 20 movement samples/second in the isolated lab.
Positions follow a computed jump arc. This is a protocol test, not a vanilla input replay."""
from kite import *
from functools import lru_cache
import heapq, math, struct, subprocess

def readfield(jar):
    path=Path(__file__).with_name("Pathfield.java")
    data=subprocess.check_output(["java","-cp",str(jar),str(path)],text=True)
    grid={}
    for line in data.splitlines():
        x,z,y,p=map(int,line.split())
        grid[x,z]=(y,p)
    return grid

@lru_cache
def arc(dy):
    dv=.42
    h=0
    out=[]
    while len(out)<18:
        h+=dv
        dv=(dv-.08)*.98
        if dv<0 and h<=dy:
            return out+[dy]
        out.append(h)
    raise AssertionError(("dy",dy))

def segment(grid,a,b,margin=.299):
    ax,az=a; bx,bz=b
    dx=bx-ax;dz=bz-az
    y=grid[a][0];dy=grid[b][0]-y
    d=math.hypot(dx,dz)
    if dy>1 or dy< -2 or not d:return None
    if d<=1.43 and dy==0:
        frames=[0]*math.ceil(d/.275)
        jump=False
    else:
        if dz<2 or d>3.17:return None
        frames=arc(dy)
        if d/len(frames)>.283:return None
        jump=True
    track=[]
    for i,h in enumerate(frames,1):
        x=ax+.5+dx*i/len(frames);z=az+.5+dz*i/len(frames)
        cells={grid.get((math.floor(x+g),math.floor(z+r)),(-500,))[0] for g in (-margin,margin) for r in (-margin,margin)}
        if max(cells)>y+h+.00001 or (not jump and y not in cells):return None
        track.append((x,y+h,z,not jump or i==len(frames)))
    return track,jump

def route(grid,start,goal,fast,margin=.299):
    q=[(0,start)]
    prev={}
    dist={start:0}
    while q:
        length,p=heapq.heappop(q)
        if dist[p]<length:continue
        if p==goal:break
        for dx in range(-2,3):
            for dz in range(0,4):
                t=(p[0]+dx,p[1]+dz)
                if t[1]>goal[1] or t not in grid:continue
                if grid[t][1] and (grid[t][1]<0)!=fast:continue
                result=segment(grid,p,t,margin)
                if not result:continue
                steps,jump=result
                cost=length+len(steps)+(2 if jump else 0)+abs(dx)*.035
                if cost>=dist.get(t,math.inf):continue
                prev[t]=(p,steps,jump)
                dist[t]=cost
                heapq.heappush(q,(cost,t))
    check(goal in prev,(start,goal,fast,"no route"))
    current=goal
    path=[];jumps=0;landings=set()
    while current!=start:
        if pad:=grid[current][1]:landings.add(pad)
        current,moves,jump=prev[current]
        path.append(moves)
        jumps+=int(jump)
    return [step for part in path[::-1] for step in part],jumps,landings

def paths(grid,start,fast):
    path=[];pads=set();leaps=0;gates=[]
    for i in range(6):
        goal=(0,42+i*40)
        part,jumps,landed=route(grid,start,goal,fast)
        path+=part
        gates.append(len(path))
        leaps+=jumps
        pads.update(landed)
        start=goal
    allpads={pad for _,pad in grid.values() if pad and (pad<0)==fast}
    check(allpads==pads,("missed",allpads-pads))
    return path,dict(speed="gold" if fast else "wide",samples=len(path),pads=len(pads),jumps=leaps,gates=gates)

def step(p,point):
    x,y,z,ground=point
    p.send(30,struct.pack(">dddB",x,y,z,int(ground)))

def test(args,files,add):
    grid=readfield(args.jar)
    configure(args.lab,True,gather=3,barrier=5,seconds=180,overrides="")
    with Trial(args.lab,args.server,files) as t:
        init(t)
        # A third runner remains by the start to keep the timing window open.
        runners,deaths,waiting,active=queue_kite(t,4)
        moving=runners[:2]
        data={}
        initial={}
        for i,n in enumerate(moving):
            p=t.client(n)
            x,y,z=p.pos
            check(y==105,(n,p.pos))
            start=(math.floor(x),math.floor(z))
            data[n]=paths(grid,start,bool(i))
            initial[n]=len(p.events)
            add("gold" if i else "wide",start=p.pos,**data[n][1])
        run=time.monotonic()
        nmax=max(len(record[0]) for record in data.values())
        for tick in range(nmax):
            for n,(path,stats) in data.items():
                if tick>=len(path):continue
                p=t.client(n)
                shifts=[v for v in p.events[initial[n]:] if v[0]=="position"]
                if shifts:
                    if tick+4>=len(path) and len(shifts)==1 and shifts[0][1]==(.5,107.5,247.5):
                        continue   # Once at the gallery, never send another race movement.
                    raise AssertionError(("correction",n,tick,path[tick-1],shifts[:3],t.ask(f"info {n}")))
                if tick%7==0 and tick+2<len(path):
                    here=path[tick];there=path[tick+2]
                    p.look(math.degrees(math.atan2(-(there[0]-here[0]),there[2]-here[2])),9)
                step(p,path[tick])
            deadline=run+(tick+1)/20
            time.sleep(max(0,deadline-time.monotonic()))
        elapsed=time.monotonic()-run
        report=t.watch(ROOM,"finished=2 ",5)
        add("both_finished",elapsed=round(elapsed,3),score=report)
        for n in moving:
            t.watch(f"info {n}","/0/107/247 ",4)
            finished=t.expect(f"info {n}","4=PAPER*1,8=RED_BED*1","role=SPECTATOR","cp=6 ","points=64 ","deaths=0 ","lives=13 ")
            check("flying=true" in finished,finished)
            add(f"passed_{n}",state=finished,positions=[v for v in t.client(n).events[initial[n]:] if v[0]=="position"][:3])
        t.raw("dr stop kite-harbor")
        t.watch(ROOM,"seats=0 ")
        for n in t.clients:
            t.expect(f"info {n}","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13")
        add("return",world=t.ask("kite"))
        complaints=[line[:175] for line in t.all_log if re.search("moved too quickly|moved wrongly|floating too long",line,re.I)]
        check(not complaints,complaints[:3])
    records=list((args.lab/'lab_primary/data/minecraft/maps').glob('*.dat'))
    add('no_persistent_maps',allocated=len(records))
    check(not records,records[:2])
if __name__=="__main__":perform(arguments(),test)
