"""Re-run local regression checks from an empty work directory. Never accepts a server address."""
import argparse, os, sys, subprocess, json, shutil
from pathlib import Path
from rig import HOME, check, sha, PAPER_SHA
from dependencies import pin

SUITES=["baseline","outside","guard","friends","menus","outcomes","preserve","race","restart","traps","traps-normal","kite","harbor","journey","storm","contacts","callbacks","edge","presentation","reserve","cold","landing","multitrack","botany","strides"]
def pilot(out,jar,deps,clean):
    classes=out/"fixture"
    classes.mkdir()
    cp=os.pathsep.join(str(p) for p in [jar,*sorted((clean/"libraries").rglob("*.jar")),*sorted(deps.rglob("*.jar"))])
    java=["javac","--release","25","-encoding","UTF-8","-cp",cp,"-d",classes]
    subprocess.run(java+sorted((HOME/"src").glob("*.java")),check=True)
    pilot=out/"RunPilot.jar"
    subprocess.run(["jar","cf",pilot,"-C",classes,".","-C",HOME/"src","plugin.yml"],check=True)
    return pilot

def courses(out,jar):
    classes=out/"geometry"
    classes.mkdir()
    subprocess.run(["javac","--release","25","-encoding","UTF-8","-cp",jar,"-d",classes,
                    HOME/"PlanCheck.java",HOME/"RouteCheck.java"],check=True)
    for cls in ("RouteCheck","PlanCheck"):
        subprocess.run(["java","-cp",str(classes)+os.pathsep+str(jar),cls],check=True)

def validate(a):
    check(sha(a.server)==PAPER_SHA,"Use the pinned Paper 26.2 build 112")
    check("eula=true" in (a.clean/"eula.txt").read_text().splitlines(),"Use your own accepted clean local Paper test copy")
    pin(a.deps,True)
    check(not a.out.exists(),"Output must be a new folder")
    for item in a.clean,a.deps,a.jar.parent:
        check(item!=a.out and item not in a.out.parents,"Output must be outside test inputs")

def trim(root):
    if root.is_symlink() or (root/".run-lab").read_text()!="Personal test instance\n":
        raise ValueError("missing local marker")
    for key in ("libraries","cache","versions"):
        folder=root/key
        if folder.is_dir() and not folder.is_symlink() and folder.resolve().parent==root:
            shutil.rmtree(folder)

def main():
    cli=argparse.ArgumentParser(description=__doc__)
    for key in ("clean","server","jar","deps","out"):cli.add_argument(key,type=lambda v:Path(v).resolve())
    cli.add_argument("--only",nargs="+",choices=SUITES)
    cli.add_argument("--keep-copies",action="store_true",help="also keep duplicated Paper runtime files")
    cli.add_argument("--quick",action="store_true",help="request tier-1 JIT in the lab")
    cli.add_argument("--build-only",action="store_true",help="run geometry checks and compile fixtures only")
    args=cli.parse_args()
    validate(args)
    if not args.build_only and "multitrack" in (args.only or SUITES):
        try:
            from yaml import SafeDumper, safe_load
        except ImportError:
            cli.error("The multitrack lab requires PyYAML. See BUILD.zh-CN.md.")
    dest=args.out
    dest.mkdir(mode=0o700,parents=True)
    courses(dest,args.jar)
    fixture=pilot(dest,args.jar,args.deps,args.clean)
    if args.build_only:return
    env=dict(os.environ,PYTHONDONTWRITEBYTECODE="1",WORLD_EDIT=str(args.deps/"provided/worldedit-bukkit-7.4.5.jar"),
             LAB_QUICK="1" if args.quick else "0")
    ledger={"jar":sha(args.jar),"tests":{},"completed":False}
    for suite in args.only or SUITES:
        print("Check",suite,flush=True)
        folder=dest/("run-"+suite)
        proof=dest/(suite+".json")
        script=HOME/(suite.split("-")[0]+".py")
        options=["--fixed"] if suite in ("presentation","baseline") else ["--normal"] if suite=="traps-normal" else []
        with (dest/(suite+".log")).open("x") as out:
            cmd=[sys.executable,"-B","-u",script,args.clean,folder,args.server,args.jar,proof,"--pilot",fixture,*options]
            subprocess.run(cmd,check=True,env=env,stdout=out,stderr=subprocess.STDOUT)
        data=json.loads(proof.read_text())
        check(data["passed"] and data["jar_sha256"]==ledger["jar"] and data["pilot_sha256"]==sha(fixture),suite)
        ledger["tests"][suite]=dict(samples=len(data["evidence"]),sha256=sha(proof))
        if not args.keep_copies:trim(folder)
        (dest/"ledger.json").write_text(json.dumps(ledger,indent=2)+"\n")
    ledger["completed"]=True
    (dest/"ledger.json").write_text(json.dumps(ledger,indent=2)+"\n")
    print("Checks complete",len(ledger["tests"]),flush=True)
if __name__=="__main__":main()
