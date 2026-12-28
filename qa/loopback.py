"""One-shot integration harness. Uses a disposable localhost Paper instance and synthetic players only."""
from collections import deque
from pathlib import Path
import contextlib, hashlib, os, queue, re, subprocess, sys, threading, time, zipfile
from lab_clients import LabClient

ROOT = Path(__file__).resolve().parents[1]
PAPER_SHA = "bd3a58cf96874e5ea6643f5f6fe9b4f5bf9e34b795fa078c2f0ee8b98b2f907e"

def until(check, timeout=8, step=.08, why="condition"):
    deadline=time.monotonic()+timeout
    last=None
    while time.monotonic()<deadline:
        last=check()
        if last:return last
        time.sleep(step)
    raise AssertionError(f"timeout for {why} (last result {last!r})")

def number(line,key):
    match=re.search(r"(?:^|\s)"+re.escape(key)+r"=(-?\d+(?:\.\d+)?)",line)
    if not match:raise AssertionError(f"missing {key!r} in {line}")
    return float(match.group(1))

def bag(line):
    return {int(slot):(item,int(count)) for slot,item,count in re.findall(r"(\d+)=([\w$]+)\*(\d+)",line)}

class Session:
    def __init__(self, folder, paper, proof_sha=None):
        self.proof_sha=proof_sha
        self.lab=Path(folder).resolve()
        self.server=Path(paper).resolve()
        self.clients={}
        self.tail=deque(maxlen=220)
        self.errors=[]
        self.replies=queue.Queue()
        self.started=threading.Event()
        self.evidence=[]
        self.all_log=[]
        self.timings={}
        self.process=None
        lean=os.getenv("LAB_LEAN","1")=="1"
        self.limits={"processors":3 if lean else 4,"xmx_mib":3072 if lean else 5100,"xms_mib":768}

    def __enter__(self):
        self.validate()
        started=time.monotonic()
        args=[str(Path(os.environ["JAVA_HOME"])/"bin"/"java") if os.getenv("JAVA_HOME") else "java",
              "-XX:ActiveProcessorCount="+str(self.limits["processors"]),
              "-Xms"+str(self.limits["xms_mib"])+"M","-Xmx"+str(self.limits["xmx_mib"])+"M","-Dfile.encoding=UTF-8",
              "-Dterminal.jline=false","-Dterminal.ansi=false","-jar",str(self.server),"--nogui"]
        if os.environ.get("LAB_QUICK")=="1":args[1:1]=["-XX:TieredStopAtLevel=1"]
        self.process=subprocess.Popen(args,cwd=self.lab,stdin=subprocess.PIPE,stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,text=True,encoding="utf8",errors="replace",bufsize=1)
        self.reader=threading.Thread(target=self._reader,daemon=True)
        self.reader.start()
        try:
            if not self.started.wait(120) or self.process.poll() is not None:
                raise RuntimeError("lab startup failed\n"+"\n".join(self.tail))
            self.timings["boot"]=round(time.monotonic()-started,2)
            self.boot_ready()
            return self
        except BaseException:
            self.stop()
            raise

    def _reader(self):
        for line in self.process.stdout:
            line=re.sub(r"\x1b\[[0-9;]*m","",line.rstrip())
            self.tail.append(line)
            self.all_log.append(line)
            if "Done (" in line and "For help" in line:self.started.set()
            if "DRTEST " in line:self.replies.put(line.partition("DRTEST ")[2])
            if ("ERROR" in line and not any(txt in line for txt in ["PaperVersionFetcher","version information","yggdrasil","Yggdrasil"])) or \
                    "Could not pass event" in line or "AssertionError" in line or "[DeathRun] Task #" in line:
                self.errors.append(line)
        self.started.set()

    def raw(self,command):
        if not self.process or self.process.poll() is not None:raise RuntimeError("lab is offline")
        if "\r" in command or "\n" in command:raise ValueError("one command at a time")
        self.process.stdin.write(command+"\n");self.process.stdin.flush()

    def ask(self,command,timeout=30):
        self.raw("drtest "+command)
        try:line=self.replies.get(timeout=timeout)
        except queue.Empty:raise AssertionError("no reply for "+command+"\n"+"\n".join(self.tail))
        key,_,response=line.partition(" ")
        if key!=command.split()[0]:
            raise AssertionError(f"lab command failed: {command} -> {line}")
        return response.strip()

    def ask_all(self,*lines):
        return [self.ask(line) for line in lines]

    def expect(self,command,*patterns):
        value=self.ask(command)
        for pat in patterns:
            if pat not in value:raise AssertionError(f"{command}: expected {pat!r}, got {value!r}")
        return value

    def await_state(self,pattern,timeout=90):
        def ready():
            state=self.ask("state")
            return state if pattern in state else False
        return until(ready,timeout,.45,pattern)

    def watch(self,query,pattern,timeout=6):
        latest=None
        def ready():
            nonlocal latest
            latest=self.ask(query)
            return latest if pattern in latest else False
        try:return until(ready,timeout,.16,query+" -> "+pattern)
        except AssertionError as failure:
            raise AssertionError(f"{failure}, last {query}: {latest}") from failure

    def client(self,n):
        p=self.clients[n]
        if p.closed:raise RuntimeError(f"client {n} disconnected: {p.events[-3:]}")
        return p

    def connect(self,n,hold_terrain_ack=False):
        old=self.clients.get(n)
        if old and not old.closed:raise AssertionError("already online")
        p=LabClient(n,trace=False,hold_terrain_ack=hold_terrain_ack)
        self.clients[n]=p
        until(lambda:p.stage=="play" and p.pos is not None and not p.closed,18,.1,f"client {n}")
        return p

    def install_clients(self,total):
        for n in range(1,total+1):
            self.connect(n)
        self.expect("ids",*(f"Lab{i:02d}=" for i in self.clients))
        return self.clients

    def leave_clients(self):
        for p in self.clients.values():p.close()
        self.clients.clear()

    def send(self,players,msg,delay=.18):
        if players=="*":players=list(self.clients)
        if isinstance(players,int):players=[players]
        for n in players:self.client(n).command(msg)
        if delay:time.sleep(delay)

    def view(self,n,action=None):
        p=self.client(n)
        before=p.screen
        if action:action()
        return until(lambda:p.screen if p.screen and p.screen!=before else False,4,.05,"screen")

    def open(self,n,msg):return self.view(n,lambda:self.client(n).command(msg))
    def use(self,n,slot,delay=.28):
        p=self.client(n);p.held(slot);time.sleep(.13);p.use();time.sleep(delay)
    def click(self,n,slot,delay=.24):
        self.client(n).click(slot);time.sleep(delay)
    def back(self,*players):
        for n in players:
            p=self.client(n)
            if p.screen:p.back()
        time.sleep(.12)

    def evidence_at(self,key,**observed):
        if self.errors:raise RuntimeError(self.errors)
        self.evidence.append({"case":key,"observed":observed})
        print("OK",key,observed,flush=True)

    def stop(self):
        self.leave_clients()
        if self.process and self.process.poll() is None:
            self.raw("stop")
            self.process.wait(120)
        if self.process:
            self.reader.join(5)
            self.process.stdin.close()
            self.process.stdout.close()
        self.process=None

    def __exit__(self,kind,exc,tb):
        if exc:print("Last lab messages:\n"+"\n".join(self.tail)[-1800:],flush=True)
        self.stop()
        if not exc and self.errors:raise RuntimeError(self.errors)

