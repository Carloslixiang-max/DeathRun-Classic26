"""Verify the private kit without extracting or executing code from its archives."""
from pathlib import Path, PurePosixPath
from zipfile import ZipFile
from io import BytesIO
from hashlib import sha256
from collections import Counter
import json, csv, sys, math, re

def require(test,key):
    if not test:raise ValueError(key)

def digest(raw):return sha256(raw).hexdigest()

def inventory(z):
    paths=z.namelist()
    index="SHA256SUMS.txt"
    require(len(paths)==len(set(paths)) and not z.testzip(),"duplicate path or CRC error")
    rows=[s.split("  ",1) for s in z.read(index).decode().splitlines()]
    require(len(rows)==len(paths)-1 and {k for _,k in rows}==set(paths)-{index},"untracked entries")
    for h,name in rows:
        p=PurePosixPath(name)
        require(not p.is_absolute() and ".." not in p.parts and "\\" not in name,name)
        require(h==digest(z.read(name)),name)
        require(not re.search("[.](log|jfr|dat|class|schem|mca|key|pem|pyc)$",name),name)

def inspect(file,server=False):
    with ZipFile(file) as z:
        inventory(z)
        doc=json.loads(z.read("build.json"))
        release=z.read("plugin/"+doc["artifact"])
        source=z.read("sources/"+doc["source"])
        require(not doc["production"] and doc["network"]=="loopback", "scope")
        require(digest(release)==doc["sha256"] and digest(source)==doc["source_sha256"],"build linkage")
        with ZipFile(BytesIO(release)) as plugin:
            desc=plugin.read("plugin.yml")
            require(plugin.testzip() is None and b'name: "DeathRun"' in desc and
                b'sj.' in desc and b'RunPilot' not in desc and
                all(not path.startswith("own/lab/") for path in plugin.namelist()),"plugin")
        with ZipFile(BytesIO(source)) as src:
            inventory(src)
            require(src.read("qa/friends.yml")==z.read("profile/friends.yml"),"profile")
            require(src.read("LICENSE")==z.read("LICENSE"),"license")
            for name in ["api/build.gradle.kts","core/build.gradle.kts","qa/verify.py","qa/journey.py","qa/landing.py","qa/multitrack.py"]:
                require(name in src.namelist(),name)
        count=0
        for k,v in doc["tests"].items():
            p=json.loads(z.read("checks/"+k+".json"))
            require(p["passed"] and p["loopback"] and p["probe"] and p["synthetic_clients"] and
                    len(p["evidence"])==v["count"] and p["jar_sha256"]==doc["sha256"] and
                    v["suite"]==p["suite"] and v["pilot"]==p["pilot_sha256"] and
                    v["quick"]==p["fast_start"] and v["utc"]==p["utc"], k)
            count+=len(p["evidence"])
        require(len(doc["tests"])==25 and count==doc["observations"],"test coverage")
        require(len({v["suite"] for v in doc["tests"].values()})==25 and
                len({v["pilot"] for v in doc["tests"].values()})==1,"suite uniqueness and probe")
        require(b"returned=8 warps=8 frames=1" in z.read("checks/history/return16.txt"),"original landing")
        resets=[e["observed"] for e in json.loads(z.read("checks/storm.json"))["evidence"]
                if e["case"].startswith("playagain")]
        require(len(resets)==3 and all("entities={TEXT_DISPLAY=7}" in s["active"] and
                "diff=0 " in s["immediate"] and s["afterReturn"]=="cells=68475 diff=0 first= entities={}"
                and not re.search("=[1-9]",s["hooks"]) for s in resets),"post-crash course drain")
        races={e["case"]:e["observed"] for e in json.loads(z.read("checks/multitrack.json"))["evidence"]}
        require(races["fixtures"]["synthetic"] and races["fixtures"]["button_counts"]==[3,23] and
                races["fixtures"]["checkpoints"]==[3,6],"legacy test rooms")
        trio=races["simultaneous"]["rooms"]
        require(len(trio)==3 and all("PLAYING seats=2 " in s for s in trio.values()),"three separate rooms")
        require(races["fire_1"]["tail"]>races["fire_1"]["head"] and races["fire_2"]["tail"]<races["fire_2"]["head"] and
                all(races["fire_"+str(i)]["origin_restored"] for i in (1,2)),"directional waves")
        require(races["primed"]["tnt"] and races["isolated_stop"]["tnt_absent"] and
                len(races["isolated_stop"]["remaining"])==2 and races["returned"]["count"]==6,"legacy arena cleanup")
        sky={e["case"]:e["observed"] for e in json.loads(z.read("checks/botany.json"))["evidence"]}
        stride={e["case"]:e["observed"] for e in json.loads(z.read("checks/strides.json"))["evidence"]}
        require(sky["both"]["restored"]==6 and len(sky["both"]["active"])==2,"coexistence")
        for name in ("frost-bells","orrery"):
            for i in range(1,13):
                line=sky[name+"_"+str(i)]["trigger"]
                require("choice="+str(i)+" " in line and re.search(r"cooldown=[1-9]",line),"button "+name+str(i))
            wins=[ev for k,ev in stride.items() if k.startswith("finish_"+name+"_")]
            require(len(wins)==2 and all("deaths=0 " in v["state"] and "cp=6 " in v["state"] and
                "points=64 " in v["state"] and len(v["teleports"])==1 for v in wins),"no shortcuts "+name)
            lanes=[v for k,v in stride.items() if k.startswith(name+"_")]
            require(len(lanes)==2 and {a["lane"] for a in lanes}=={"wide","gold"}
                    and all(a["pads"]==18 for a in lanes),"two routes "+name)
        require(sky["auto_rotate"]["order"][-1]=="kite-harbor" and
                sky["two_way_tie"]["order"][-1]==sky["auto_rotate"]["order"][0] and
                sky["one_vote"]["order"]==sky["two_way_tie"]["order"],"map rotation")
        ext=json.loads(z.read("checks/original-summary.json"))
        require(ext["jar"]==doc["sha256"] and not ext["production"] and
            [len(r["devices"]) for r in ext["records"]]==[3,23] and
            all(r["changed"]==0 and r["returned"]==3 for r in ext["records"]),"old maps")
        jt=json.loads(z.read("checks/junit.json"))
        require(jt["counts"]==doc["junit"] and jt["counts"]["tests"]>=136 and
                all(jt["counts"][k]==0 for k in ["failures","errors","skipped"]),"unit results")
        series=json.loads(z.read("checks/timing.json"))
        samples=0
        for t in ("cold","reserve","landing"):
            rows=list(csv.DictReader(z.read("checks/"+t+".csv").decode().splitlines()))
            samples+=len(rows)
            require(all(int(b["tick"])==int(a["tick"])+1 for a,b in zip(rows,rows[1:])),t)
            groups=Counter(row["label"] for row in rows)
            require(groups=={k:m["n"] for k,m in series[t].items()},t)
            for phase,metric in series[t].items():
                elapsed=sorted(float(x["ms"]) for x in rows if x["label"]==phase)
                require(all(math.isfinite(v) and v>=0 for v in elapsed),t)
                require(round(elapsed[-1],3)==metric["peakMs"] and
                        round(elapsed[math.ceil(.95*len(elapsed))-1],3)==metric["p95Ms"],(t,phase))
            if t=="landing":
                remain=[int(x["active"]) for x in rows if x["label"]=="complete"]
                require([x for j,x in enumerate(remain) if j==0 or x!=remain[j-1]]==list(range(8,-1,-1)),"return sequence")
        before=json.loads(z.read("checks/history/hidden18.json"))
        require(digest(z.read("checks/history/hidden18.png"))==before["image_sha256"] and
                before["jar_sha256"]!=doc["sha256"] and before["shown_rows"]==0,"old view")
        hud=z.read("checks/presentation.json")
        require(b"rows=9 visible=9 " in hud and b"rows=8 visible=8 " in hud,"client-facing scoreboard rows")
        if server:
            require(doc["edition"]=="server" and doc["current_client_captures"] is False,"explicit maintenance edition")
            require(not any(n.startswith("captures/") or n in ("Kite-Atlas.html","checks/vanilla.json","checks/guide-layout.json")for n in z.namelist()),
                    "no inherited shots or atlas")
            require("本包不含本版实机图册" in z.read("实测记录.md").decode(),"server scope")
            require(jt["counts"]["tests"]>=146 and any(k.endswith("CoursePreloadTest.xml") for k in jt["suites"]),
                    "watchdog unit coverage")
            print(doc["artifact"],"JUnit",jt["counts"]["tests"],"Paper",len(doc["tests"]),"observations",count,
                  "ticks",samples,"server only, no client captures","OK")
            return
        require(doc.get("edition","illustrated")=="illustrated","illustrated edition required")
        layouts=json.loads(z.read("checks/guide-layout.json"))
        require(len(layouts)==8 and all(x["photos"]==31 and x["offline"] and not x["errors"] and
            x["touchSwipe"]==(x["width"]<761) and x["allChapters"] for x in layouts),"photo navigation")
        shots=json.loads(z.read("checks/vanilla.json"))
        require(shots["jar"]==doc["sha256"],"capture linkage")
        for name,h in shots["images"].items():
            pic=z.read("captures/"+name)
            require(pic[:8]==b"\x89PNG\r\n\x1a\n" and digest(pic)==h,name)
        html=z.read("Kite-Atlas.html")
        require(doc["sha256"].encode() in html and html.count(b"data:image/webp;base64,")==len(shots["images"]),"guide")
        print(doc["artifact"],"JUnit",jt["counts"]["tests"],"Paper",len(doc["tests"]),"observations",count,
              "ticks",samples,"captures",len(shots["images"]),"OK")

if __name__=="__main__":
    import argparse
    cli=argparse.ArgumentParser()
    cli.add_argument("file",type=Path)
    cli.add_argument("--server-only",action="store_true")
    args=cli.parse_args()
    inspect(args.file,args.server_only)
