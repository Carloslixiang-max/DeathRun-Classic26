"""On-disk test copies are local, disposable and entirely separate from game data."""
from pathlib import Path
import argparse, datetime, hashlib, json, re, shutil, time, os
from loopback import Session, PAPER_SHA, until

HOME=Path(__file__).resolve().parent
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
def check(x,desc):
    if not x:raise AssertionError(desc)

def fresh(clean,folder,server,jar,probe=None):
    check(not folder.exists() and folder.name.startswith("run-"),"supply a new run-* output folder")
    check(sha(server)==PAPER_SHA,"expected Paper build 112")
    check("eula=true" in (clean/"eula.txt").read_text().splitlines(),"agree to the EULA on the local test copy first")
    folder.mkdir(mode=0o700,parents=True,exist_ok=False)
    for src in ("libraries","cache","versions"):
        paths=clean/src
        check(paths.is_dir() and not paths.is_symlink() and not any(p.is_symlink() for p in paths.rglob("*")),src)
        shutil.copytree(paths,folder/src)
    (folder/".run-lab").write_text("Personal test instance\n")
    shutil.copyfile(clean/"eula.txt",folder/"eula.txt")
    shutil.copyfile(HOME/"flat.properties",folder/"server.properties")
    (folder/"config").mkdir()
    (folder/"config/paper-global.yml").write_text("_version: 31\nspark:\n  enabled: false\n")
    ext=folder/"plugins"
    ext.mkdir()
    (ext/"bStats").mkdir()
    (ext/"bStats/config.yml").write_text("enabled: false\n")
    files={"Run.jar":jar,"WorldEdit.jar":Path(os.environ["WORLD_EDIT"])}
    if probe:files["RunPilot.jar"]=probe
    for name,file in files.items():
        check(not file.is_symlink() and file.is_file(),name)
        shutil.copyfile(file,ext/name)
    return {k:sha(v) for k,v in files.items()}

class Trial(Session):
    def validate(self):
        lab=self.lab
        check(lab.name.startswith("run-") and (lab/".run-lab").is_file(),"missing local marker")
        check(sha(self.server)==PAPER_SHA,"different Paper")
        props=dict(l.partition("=")[::2] for l in (lab/"server.properties").read_text().splitlines() if "=" in l)
        for k,v in {"server-ip":"127.0.0.1","server-port":"26352","level-name":"lab_primary","enable-rcon":"false","enable-query":"false","online-mode":"false"}.items():
            check(props.get(k)==v,"not a loopback lab "+k)
        check("eula=true" in (lab/"eula.txt").read_text().splitlines(),"EULA missing")
        check({f.name:sha(f) for f in (lab/"plugins").glob("*.jar")}==self.proof_sha,"modified plugin set")
    def boot_ready(self):
        if "RunPilot.jar" in self.proof_sha:self.expect("ping","ready")
        check(any("[DeathRun] Enabling" in l for l in self.all_log),"Run missing")
        check(not self.errors,self.errors[:3])
        print("Loopback started",self.proof_sha["Run.jar"][:12],self.timings,flush=True)
    def console(self,command,observed,timeout=12):
        at=len(self.all_log)
        self.raw(command)
        return until(lambda:next((l for l in self.all_log[at:] if observed in l),None),timeout,.13,observed)
    def tell(self,pid,cmd,sec=.6):
        client=self.client(pid);start=len(client.events);self.send(pid,cmd,sec)
        return [str(t) for t in client.events[start:]]
    def __exit__(self,kind,exc,tb):
        if not exc and self.process and self.process.poll() is None:
            self.leave_clients()
            if "RunPilot.jar" in self.proof_sha:until(lambda:not self.ask("ids"),10,.11,"logout")
            else:time.sleep(1)
        self.stop()
        if not exc:check(not self.errors,self.errors[:6])

def arguments(extra=None):
    cli=argparse.ArgumentParser()
    for p in ("clean","lab","server","jar","output"):cli.add_argument(p,type=Path)
    cli.add_argument("--pilot",type=Path)
    if extra:extra(cli)
    args=cli.parse_args()
    check(not args.output.exists(),"choose a new proof file")
    return args

def perform(args,fn):
    files=fresh(args.clean,args.lab,args.server,args.jar,args.pilot)
    result={"utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"suite":args.lab.name,
            "we_sha256":files["WorldEdit.jar"],"jar_sha256":files["Run.jar"],"paper":"26.2 build 112","paper_sha256":PAPER_SHA,"loopback":True,
            "synthetic_clients":True,"probe":bool(args.pilot),"pilot_sha256":files.get("RunPilot.jar"),
            "fast_start":os.getenv("LAB_QUICK")=="1","client_distance":int(os.getenv("LAB_CLIENT_VIEW","4")),
            "evidence":[],"passed":False}
    def add(label,**obs):
        result["evidence"].append({"case":label,"observed":obs})
        print(label,obs,flush=True)
    try:
        fn(args,files,add)
        result["passed"]=True
    except BaseException as e:
        result["error"]=type(e).__name__
        raise
    finally:
        args.output.parent.mkdir(parents=True,exist_ok=True)
        args.output.write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n",encoding="utf8")
