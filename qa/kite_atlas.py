"""Assemble a self-contained route reader. No network access. Uses the tested course JAR and genuine captures."""
from pathlib import Path
import argparse,base64,hashlib,json,math,subprocess
from journey import readfield,paths

HOME=Path(__file__).resolve().parent
ROOT=HOME.parent
VERSION="1"
def require(ok,note):
    if not ok: raise ValueError(note)
def tested(filename):
    result=json.loads(Path(filename).read_text())
    require(result["passed"] and result["synthetic_clients"] and result["loopback"],"需要通过的隔离测试记录")
    return {e["case"]:e["observed"] for e in result["evidence"]}, result["jar_sha256"]

def field(jar,proof):
    measured,digest=tested(proof)
    require(hashlib.sha256(jar.read_bytes()).hexdigest()==digest,"轨迹与构建版本不一致")
    grid=readfield(jar)
    rows=subprocess.check_output(["java","-cp",str(jar),str(HOME/"KiteIndex.java")],text=True).splitlines()
    require(len(rows)==19,"门或机关数量不符")
    blocks,chunks,palette,end=map(int,rows[0].split())
    stages=[]
    for i,line in enumerate(rows[1:7]):
        name,score,z=line.split()
        last=int(z)
        tiles=[[x,row-last+40,y-105,(-1 if pad<0 else int(pad>0))] for (x,row),(y,pad) in grid.items()
               if last-40<=row<=last]
        stages.append(dict(n=i+1,gate=name,score=int(score),z=last,tiles=tiles,devices=[]))
    for line in rows[7:]:
        num,label,left,right,start,stop=line.split()
        stage=stages[(int(num)-1)//2]
        scale=40-stage["z"]
        stage["devices"].append(dict(n=int(num),name=label,x1=int(left),x2=int(right),z1=int(start)+scale,z2=int(stop)+scale))
    for route in ("wide","gold"):
        data=measured[route]
        x,y,z=data["start"]
        path,stats=paths(grid,(math.floor(x),math.floor(z)),route=="gold")
        require(all(data[k]==stats[k] for k in ("gates","samples","jumps","pads")),"当前跑法与测试记录不同")
        whole=[(x,y,z,True)]+path
        for i,stage in enumerate(stages):
            start=stats["gates"][i-1] if i else 0
            finish=stats["gates"][i]
            coords=[]
            jumps=0
            for frame,(a,h,b,land) in enumerate(whole[start:finish+1]):
                if not land and coords and coords[-1][-1]:jumps+=1
                coords.append([round(a,3),round(b-stage["z"]+40,3),round(h-105,3),int(land)])
            stage[route]=dict(points=coords,jumps=jumps,fromTick=start,toTick=finish)
    return dict(v=VERSION,digest=digest,stages=stages,blocks=blocks,chunks=chunks,palette=palette,end=end)
def photo(src,quality=85):
    require(src.is_file() and not src.is_symlink(),src.name)
    buf=subprocess.check_output(["ffmpeg","-v","error","-threads","2","-i",str(src),"-frames:v","1","-c:v","libwebp",
       "-compression_level","5","-quality",str(quality),"-f","webp","pipe:1"])
    return "data:image/webp;base64,"+base64.b64encode(buf).decode("ascii")
def dump(x):return json.dumps(x,ensure_ascii=False,separators=(",",":")).replace("<",r"\u003c")
def main():
    cli=argparse.ArgumentParser()
    cli.add_argument("jar",type=Path)
    cli.add_argument("proof",type=Path)
    cli.add_argument("--output",type=Path,default=ROOT/"previews/Kite-Atlas.html")
    cli.add_argument("--data-only",action="store_true")
    args=cli.parse_args()
    g=field(args.jar,args.proof)
    args.output.parent.mkdir(parents=True,exist_ok=True)
    if args.data_only:
        args.output.write_text(dump(g)+"\n");return
    src=ROOT/"previews/client"
    pictures={p.stem[5:]:photo(p,90 if p.stem.endswith("hud") else 85) for p in sorted(src.glob("kite-*.png"))}
    core=["hero","lobby","finish","horizon","runner-hud","death-hud","operator","night"]
    require(all(n in pictures for n in core+["gate"+str(i) for i in range(1,7)]),list(pictures))
    html=(HOME/"kite_guide.html").read_text().replace("__KITE_LAYOUT__",dump(g)).replace("__KITE_SHOTS__",dump(pictures))
    args.output.write_text(html)
    print(len(pictures),"views",len(html.encode()),"bytes",g["digest"][:12])
if __name__=="__main__":main()
