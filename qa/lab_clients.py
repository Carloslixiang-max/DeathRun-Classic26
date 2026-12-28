"""Loopback-only QA clients for a local DeathRun plugin on isolated Paper 26.2 (protocol 776).
No credentials, paid services, production network, remote destinations, or game assets.
They acknowledge packets and menu actions. They do not render a Minecraft screen.
"""
import socket, threading, struct, re, zlib, time, sys, uuid, shlex, os
from collections import Counter
CLIENT_VIEW=int(os.getenv("LAB_CLIENT_VIEW","4"))
if CLIENT_VIEW not in range(2,13):raise ValueError("invalid local client view distance")
port = 26352
ip = "127.0.0.1"
def vi(i):
    if not 0 <= i < (1<<31): raise ValueError(i)
    return bytes([(i&127)|128])+vi(i>>7) if i>=128 else bytes([i])
def txt(t):
    b=t.encode()
    return vi(len(b))+b
def take(b):
    i=0
    for j in range(5):
        n=b[j]
        i|=(n&127)<<(j*7)
        if n<128:return i,b[j+1:]
    raise ValueError("varint")
def visible(x):
    return " ".join(re.findall(r"[\u4e00-\u9fffA-Za-z0-9↑↓→%#_.！？，：。、/·+× -]+",x.decode("utf8","ignore"))).strip()
class LabClient:
    def __init__(self,n,trace=True,hold_terrain_ack=False):
        self.hold_terrain_ack=hold_terrain_ack
        self.hold_death=False
        if not 1<=n<=12: raise ValueError("lab index")
        self.n=n
        self.trace=trace
        self.name=f"Lab{n:02d}"
        self.counts=Counter()
        self.threshold=None
        self.lock=threading.Lock()
        self.stage="login"
        self.closed=False
        self.yaw=self.pitch=0.
        self.pos=None
        self.hp=None
        self.screen=0
        self.menu_received=0
        self.state=0
        self.events=[]
        # Observe only markers of the on-demand source book, never player item data.
        self.book_opens=0
        self.source_pages=0
        self.source_hints=0
        self.source_chats=0
        self.pack_push=[]
        self.pack_pop=[]
        self.cues=Counter()
        self.sock=socket.create_connection((ip,port),5)
        self.sock.settimeout(60)
        self.send(0,vi(776)+txt(ip)+struct.pack(">HB",port,2))
        self.send(0,txt(self.name)+uuid.UUID(int=n).bytes)
        self.thread=threading.Thread(target=self.run,daemon=True)
        self.thread.start()
    def log(self,*info):
        self.events.append(info)
        if self.trace:print(self.name,*info,flush=True)
    def send(self,i,b=b""):
        payload=vi(i)+b
        with self.lock:
            if self.threshold is not None:
                payload=(vi(len(payload))+zlib.compress(payload)) if len(payload)>=self.threshold else b"\0"+payload
            self.sock.sendall(vi(len(payload))+payload)
    def read(self,n):
        a=[]
        while n:
            chunk=self.sock.recv(n)
            if not chunk:raise EOFError
            a.append(chunk)
            n-=len(chunk)
        return b"".join(a)
    def packet(self):
        n=0
        for idx in range(5):
            x=self.read(1)[0]
            n|=(x&127)<<(7*idx)
            if x<128:break
        if n>1<<22:raise ValueError("size")
        d=self.read(n)
        if self.threshold is not None:
            size,d=take(d)
            if size:d=zlib.decompress(d)
        return take(d)
    def run(self):
        try:
            while not self.closed:
                i,d=self.packet()
                self.counts[self.stage,i]+=1
                if self.stage=="login":
                    if i==3:self.threshold=take(d)[0]
                    if i==2:
                        self.send(3)
                        self.stage="config"
                        self.info()
                    if i==1:raise ValueError("requires an isolated, private offline fixture")
                    if i==0:self.log("login rejected",visible(d)[:200])
                elif self.stage=="config":
                    if i==14:self.send(7,vi(0))
                    if i==3:
                        self.send(3)
                        self.stage="play"
                    if i in [4,5]:self.send(i,d)
                    if i==2:self.log("config rejected",visible(d)[:200])
                else:
                    if i==117 and d[:1]==bytes(1):
                        size,body=take(d[1:])
                        key=body[:size].decode("utf8","replace")
                        if ":" in key:self.cues[key]+=1
                    if i==58:self.book_opens+=1
                    if i in (18,20,108,110):
                        if b"/dr source" in d:self.source_hints+=1
                        if (b"AGPL-3.0" in d and b"open_url" in d
                            and b"https://github.com/Carloslixiang-max/DeathRun-Classic26/tree/sanjie-sj24" in d):
                            self.source_pages+=1
                    if i in (121,112,114,68,32,87) and (
                            b"AGPL-3.0" in d or b"github.com/" in d or b"/dr source" in d):
                        self.source_chats+=1
                    if i==81:self.pack_push.append(d[:16])
                    if i==80:self.pack_pop.append(d[1:17] if d[0] else None)
                    if i==44:self.send(28,d)
                    if i==61:self.send(45,d)
                    if i==11:self.send(11,struct.pack(">f",4.0))
                    if i==118:
                        self.send(16)
                        self.stage="config"
                        self.info()
                    if i==72:
                        tid,d=take(d)
                        nums=struct.unpack(">ddddddffI",d[:60])
                        xyz=list(nums[:3])
                        if self.pos:
                            for j in range(3):
                                if nums[-1]&(1<<j):xyz[j]+=self.pos[j]
                        self.pos=tuple(xyz)
                        self.yaw,self.pitch=nums[6:8]
                        if getattr(self,"hold_terrain_ack",False):
                            self.held_teleport=tid
                        else:
                            self.send(0,vi(tid))
                            self.send(44)
                        self.log("position",tuple(round(x,2) for x in self.pos))
                    if i in [49,82]:self.log("login" if i==49 else "dimension")
                    if i==104:self.hp=struct.unpack(">f",d[:4])[0]
                    if i==59:
                        self.menu_received=0
                        self.screen,d=take(d);typ,d=take(d)
                        self.log("screen",self.screen,typ,visible(d))
                    if i==17:self.screen=0
                    if i in (18,20):
                        win,d=take(d)
                        if win==self.screen:
                            self.state=take(d)[0]
                            if i==18:self.menu_received=win
                    if i in (121,112,114,68,32):
                        self.log("message",i,visible(d)[:330])
                    if i==68 and not self.hold_death:self.send(12,vi(0))
        except (EOFError,OSError,ValueError,struct.error) as err:
            if not self.closed:self.log("stopped",self.stage,type(err).__name__,str(err))
        finally:self.close()
    def info(self):
        self.send(0,txt("zh_cn")+bytes([CLIENT_VIEW,0,1,127,1,0,0,0]))
    def loaded(self):
        self.hold_terrain_ack=False
        if getattr(self,"held_teleport",None) is not None:
            self.send(0,vi(self.held_teleport))
            self.held_teleport=None
        self.send(44)
    def pack_reply(self,status,idx=-1):
        # Acknowledge only the synthetic fixture. No URL is resolved or downloaded.
        if self.pack_push[idx]!=uuid.UUID("6a9c49c8-c298-4cf5-b752-01b134c055d0").bytes:
            raise ValueError("unexpected pack id")
        self.send(49,self.pack_push[idx]+vi(status))
    def command(self,msg):
        self.send(7,txt(msg.lstrip("/")))
    def click(self,slot,button=0,mode=0):
        self.send(18,vi(self.screen)+vi(self.state)+struct.pack(">hB",slot,button)+vi(mode)+vi(0)+b"\0")
    def shiftmove(self,slot):self.click(slot,0,1)
    def swap(self):self.send(41,vi(6)+struct.pack(">qB",0,0)+vi(0))
    def crouch(self,on):self.send(43,bytes([32 if on else 0]))
    def vault(self):
        self.crouch(True)
        time.sleep(.17)
        self.swap()
        time.sleep(.12)
        self.crouch(False)
    def back(self):
        self.send(19,vi(self.screen))
        self.screen=0
        self.menu_received=0
    def move(self,x,y,z):
        self.pos=(x,y,z)
        self.send(30,struct.pack(">dddB",x,y,z,1))
    def use(self,hand=0):
        self.send(67,vi(hand)+vi(0)+struct.pack(">ff",self.yaw,self.pitch))
    def look(self,yaw,pitch=0):
        self.yaw,self.pitch=yaw,pitch
        self.send(32,struct.pack(">ffB",yaw,pitch,1))
    def release(self):self.send(41,vi(5)+struct.pack(">qB",0,0)+vi(0))
    def attack(self,target):self.send(1,vi(target))
    def interact(self,target,secondary=False):self.send(26,vi(target)+vi(0)+vi(0)+bytes([int(secondary)]))
    def jump(self,on):self.send(43,bytes([16 if on else 0]))
    def useon(self,x,y,z,face=1):
        pos=((x&0x3ffffff)<<38)|((z&0x3ffffff)<<12)|(y&0xfff)
        self.send(66,vi(0)+struct.pack(">Q",pos)+vi(face)+struct.pack(">fff??",.5,.9,.5,False,False)+vi(0))
    def held(self,slot):self.send(53,struct.pack(">h",slot))
    def close(self):
        if not self.closed:
            self.closed=True
            self.sock.close()
