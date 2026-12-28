"""Package matching, audited DeathRun builds. No connections, no deployment."""
from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
from verify import SUITES
from loopback import PAPER_SHA
from tick_stats import profile
import json, sys, re, hashlib, xml.etree.ElementTree as ElementTree, argparse, io

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/"dist"
VERSION=re.search(r'project.version = "([^"]+)"',(ROOT/"build.gradle.kts").read_text())[1]
JAR=f"DeathRun-Classic26-{VERSION}.jar"
KIT="DeathRunRepair-Kit-26.2.zip"
SRC="DeathRunRepair-Source-26.2.zip"
ORIGIN="a763fa7a708a02ee6166cb29ad3ed9dd9ee46b6a"
GUIDE="Kite-Atlas.html"
PACKAGE_DOCS=["LICENSE","README.md","QUICKSTART.zh-CN.md","OPERATIONS.zh-CN.md","BUILD.zh-CN.md"]
def check(ok,why):
    if not ok:raise RuntimeError(why)
def digest(payload):return hashlib.sha256(payload).hexdigest()
def payload(v):
    if isinstance(v,Path):
        check(v.is_file() and not v.is_symlink(),v)
        return v.read_bytes()
    return v.encode("utf-8") if isinstance(v,str) else v
def inventory(mapping):
    return "".join(digest(payload(v))+"  "+k+"\n" for k,v in sorted(mapping.items()))
def encode(path,mapping):
    path.parent.mkdir(parents=True,exist_ok=True)
    part=path.with_suffix(".building")
    data={k:payload(v) for k,v in mapping.items()}
    data["SHA256SUMS.txt"]=inventory(data).encode("utf-8")
    with ZipFile(part,"w") as z:
        for name,body in sorted(data.items()):
            check(not Path(name).is_absolute() and ".." not in Path(name).parts,name)
            check(not re.search(r"(?:\.snapshot|\.schem|\.log|\.pyc|\.dat|\.pem)$",name),name)
            if name.endswith((".md",".py",".java",".kt",".kts",".json",".txt",".yml",".html",".properties")):
                check(not re.search(rb"(?:/work[s]pace/|BEGIN [A-Z ]*PRIVATE KEY|gh[p]_[a-zA-Z0-9]{10,}|[.]com/panel/server/\w+)",body),name)
            info=ZipInfo(name,(2026,12,27,0,0,0))
            info.create_system=3
            info.external_attr=(0o100755 if name.endswith(".sh") else 0o100644)<<16
            z.writestr(info,body,compress_type=ZIP_DEFLATED,compresslevel=7)
    with ZipFile(part) as z:
        check(z.testzip() is None and set(z.namelist())==data.keys(),"archive invalid")
        for name,body in data.items():check(z.read(name)==body,name)
    part.replace(path)
    print(path.name,len(data),path.stat().st_size,digest(payload(path)),flush=True)

def source_data():
    files=[*PACKAGE_DOCS,"build.gradle.kts","settings.gradle.kts","gradle.properties",
            "core/build.gradle.kts","api/build.gradle.kts"]
    for root,ext in [("core/src",(".java",".yml")),("api/src",(".java",".yml")),
                     ("notices",(".txt",".md")),("qa",(".py",".java",".yml",".properties",".html",".lock"))]:
        for path in (ROOT/root).rglob("*"):
            if path.is_symlink():raise ValueError(path)
            if path.is_file() and path.suffix in ext:files.append(path.relative_to(ROOT).as_posix())
    check(len(files)==len(set(files)),"duplicate file")
    check(sum("/src/main/" in name for name in files)>120,"incomplete")
    check("qa/verify.py" in files and "qa/src/RunPilot.java" in files,"missing fixture source")
    return {name:ROOT/name for name in files}

def outcomes(xml):
    suites={f.name:ElementTree.parse(f).getroot() for f in xml.glob("TEST-*.xml")}
    report={name:{k:int(r.get(k)) for k in ("tests","failures","errors","skipped")} for name,r in suites.items()}
    totals={k:sum(parts[k] for parts in report.values()) for k in ("tests","failures","errors","skipped")}
    check(totals["tests"]>=136 and not any(totals[k] for k in ("failures","errors","skipped")),totals)
    return dict(counts=totals,suites=report)

def nice(data):
    return json.dumps(data,ensure_ascii=False,indent=2,sort_keys=True)+"\n"

def check_plugin(plugin):
    with ZipFile(io.BytesIO(plugin)) as jar:
        names=jar.namelist()
        check(jar.testzip() is None and VERSION.encode() in jar.read("plugin.yml"),"wrong build")
        check(not any("RunPilot" in k or k.startswith("own/lab/") or
             k.lower().endswith((".nbs",".ogg",".mp3",".schem",".mca",".dat")) for k in names),"unexpected resource in jar")
        check(any(p.endswith("harbor/KitePlan.class") for p in names),"missing course")
        check(any(p.endswith("plugin/SourceOffer.class") for p in names),"missing license notice")
def write_kit(evidence,rebuilt,summary,server=False):
    # Re-check both the source bytes and a clean build before associating results with a package.
    files=source_data()
    with ZipFile(OUT/SRC) as archive:
        check(set(archive.namelist())==set(files)|{"SHA256SUMS.txt"},"unexpected source contents")
        check(archive.read("SHA256SUMS.txt")==inventory(files).encode("utf8"),"changed sources after clean build")
        for name,value in files.items():check(archive.read(name)==payload(value),name)
    compiled=payload(ROOT/"core/build/libs"/JAR)
    check(compiled==payload(rebuilt/"core/build/libs"/JAR),"clean rebuild mismatch")
    check_plugin(compiled)
    jarsha=digest(compiled)
    unit=outcomes(ROOT/"core/build/test-results/test")
    fresh=outcomes(rebuilt/"core/build/test-results/test")
    check(fresh==unit,"different clean build test results")
    reports={"checks/junit.json":nice(unit),"checks/geometry.txt":evidence/"geometry.txt"}
    if not server:
        reports.update({"checks/vanilla.json":evidence/"vanilla.json","checks/guide-layout.json":evidence/"guide-layout.json"})
    facts={"artifact":JAR,"sha256":jarsha,"source":SRC,"source_sha256":digest(payload(OUT/SRC)),
           "origin":ORIGIN,"junit":unit["counts"],"tests":{},"network":"loopback",
           "real_multiplayer":False,"production":False}
    timing={}
    for key in SUITES:
        data=json.loads((evidence/(key+".json")).read_text())
        check(data["jar_sha256"]==jarsha and data["paper_sha256"]==PAPER_SHA and data["loopback"] and
               data["synthetic_clients"] and data["passed"] and data["probe"] and data["evidence"],key)
        check(data["we_sha256"]=="e5696a6d064b9969437a8888be91b0941148a28e0c3736de1554a00254a5d142",key)
        check(len({s['case'] for s in data['evidence']})==len(data['evidence']),"repeated observation "+key)
        facts["tests"][key]=dict(suite=data["suite"],pilot=data["pilot_sha256"],count=len(data["evidence"]),quick=data["fast_start"],utc=data["utc"])
        reports["checks/"+key+".json"]=nice(data)
        if key in ("landing","reserve","cold"):
            csv=evidence/(key+".csv")
            reports["checks/"+key+".csv"]=csv
            timing[key]=profile(csv)
    extra=json.loads((evidence/"original-summary.json").read_text())
    check(extra["jar"]==jarsha and not extra["production"]
          and [x["scanned"] for x in extra["records"]]==[838,10182]
          and all(x["changed"]==0 for x in extra["records"]),"de-identified old map test")
    reports["checks/original-summary.json"]=nice(extra)
    check("per_tick" in reports["checks/landing.json"],"exit cadence")
    reports["checks/timing.json"]=nice(timing)
    for n in ["orig10","base02","base01","callback11","contact10","ui12","landing16"]:
        data=json.loads((evidence/("before-"+n+".json")).read_text())
        check(data["jar_sha256"]!=jarsha and data["loopback"] and data["synthetic_clients"],n)
        reports["checks/history/"+n+".json"]=nice(data)
    past=payload(evidence/"return16.txt")
    check(re.fullmatch(rb"AssertionError: returned=8 warps=8 frames=1 internal=0 staff=0 ticks=\[\d+\]\n",past),
          "missing original one-tick return trace")
    reports["checks/history/return16.txt"]=past
    historical=json.loads((evidence/"hidden18.json").read_text())
    hidden=evidence/"hidden18.png"
    check(historical["jar_sha256"]!=jarsha and digest(payload(hidden))==historical["image_sha256"] and
          "rows=9" in historical["server"] and historical["shown_rows"]==0,"incorrect pre-fix HUD record")
    reports["checks/history/hidden18.json"]=nice(historical)
    reports["checks/history/hidden18.png"]=hidden
    facts["observations"]=sum(i["count"] for i in facts["tests"].values())
    check(len(SUITES)==len(facts["tests"]),"tests")
    geometry=payload(reports["checks/geometry.txt"]).decode()
    check(geometry.count("pads reachable")==12 and "obstacles 0 art" in geometry,"invalid course")
    # The maintenance kit is a separate product, with no current footage or atlas.
    # Keep the complete game and old-map tests mandatory for both.
    facts["edition"]="server" if server else "illustrated"
    facts["current_client_captures"]=not server
    illustrations={}
    if not server:
        visual=json.loads(payload(reports["checks/vanilla.json"]))
        check(visual["jar"]==jarsha,"capture build")
        screenshots={k:ROOT/"previews/client"/k for k in visual["images"]}
        check(len(screenshots)>=31,"missing photos")
        for k,file in screenshots.items():
            check(re.fullmatch(r"kite-[a-z0-9-]+\.png",k) and digest(payload(file))==visual["images"][k],k)
        guide=ROOT/"previews"/GUIDE
        check(jarsha.encode() in payload(guide) and not b"__KITE_LAYOUT__" in payload(guide),"outdated guide")
        all_widths=json.loads(payload(reports["checks/guide-layout.json"]))
        check({x["width"] for x in all_widths}=={1440,1024,768,760,430,390,360,320} and
              all(x["offline"] and not x["errors"] and x["allChapters"] and x["photos"]==len(screenshots)
                  and x["touchSwipe"]==(x["width"]<761) for x in all_widths),"layout proof")
        illustrations={**{"captures/"+k:v for k,v in screenshots.items()}, GUIDE:guide}
    else:
        check(not any((evidence/x).exists() for x in ("vanilla.json","guide-layout.json")),
              "keep server-only evidence separate from illustrated evidence")
        check(unit["counts"]["tests"]>=146 and any(x.endswith("CoursePreloadTest.xml") for x in unit["suites"]),
              "preload watchdog tests")
        check("本包不含本版实机图册" in payload(summary).decode(),"label this server-only kit")
    kit={**{k:ROOT/k for k in PACKAGE_DOCS},**{k:v for k,v in files.items() if k.startswith("notices/")},
         **illustrations,**reports,"build.json":nice(facts),
         "plugin/"+JAR:compiled,"profile/friends.yml":ROOT/"qa/friends.yml",
         "实测记录.md":summary,"sources/"+SRC:OUT/SRC}
    check(jarsha[:12].encode() in payload(summary),"test report references different revision")
    encode(OUT/KIT,kit)
    for key in ("plugin/"+JAR,"profile/friends.yml",GUIDE,"实测记录.md","build.json","checks/timing.json"):
        if server and key==GUIDE:continue
        filename=OUT/Path(key).name
        filename.write_bytes(payload(kit[key]))
    root_names=[KIT,SRC,JAR,"friends.yml",GUIDE,"实测记录.md","build.json","timing.json"]
    if server:root_names.remove(GUIDE)
    (OUT/"SHA256SUMS.txt").write_text(inventory({k:OUT/k for k in root_names}))

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--kit",nargs=3,type=Path,metavar=("EVIDENCE","REBUILD","SUMMARY"))
    parser.add_argument("--server-only",action="store_true",help="maintenance kit without the photo gallery")
    args=parser.parse_args()
    if args.server_only: OUT=ROOT/"dist-server"
    if not args.kit and (OUT/SRC).exists():parser.error("archive existing sources before another build")
    if args.kit and (OUT/KIT).exists():parser.error("archive existing kit before another build")
    if args.kit:write_kit(*args.kit, server=args.server_only)
    else:encode(OUT/SRC,source_data())
