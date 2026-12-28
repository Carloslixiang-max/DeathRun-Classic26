"""A loopback-only interruption immediately after one runner has left. No production server or files."""
from race import *
import gzip, os, uuid, hashlib
def who(n):
    return str(uuid.UUID(bytes=hashlib.md5(f"OfflinePlayer:Lab{n:02d}".encode()).digest(),version=3))
def item(name):
    value=("minecraft:"+name).encode("ascii")
    return b"\x08\x00\x02id"+len(value).to_bytes(2,"big")+value

def test(args,files,add):
    recovery=args.lab/"plugins/DeathRun/recovery"
    data=args.lab/"lab_primary/players/data"
    def saved(i):return gzip.decompress((data/(who(i)+".dat")).read_bytes())
    def journal(i):return recovery/(who(i)+".yml")
    outside=item("gold_block")
    with Trial(args.lab,args.server,files) as t:
        queue(t)
        rs,ds,initial,info=launch(t)
        t.watch("state","barrier=0",10)
        n=rs[0]
        t.console("save-all flush","Saved the game",45)
        check(all(journal(i).is_file() and outside not in saved(i) for i in range(1,5)),"no active journal or old inventory")
        t.send(n,"/dr leave",.12)
        t.watch(f"info {n}","pending=false")
        actual=outside in saved(n)
        remaining={i:journal(i).is_file() for i in range(1,5)}
        add("before_loss",room=initial,returned=n,inventory_saved=actual,outstanding=remaining)
        check(not remaining[n] and sum(remaining.values())==3,remaining)
        # Simulate power failure only in the fresh, marker-validated localhost subprocess created above.
        t.validate()
        check(t.process.poll() is None and t.process.pid!=os.getpid(),"unexpected target")
        t.process.kill()
        t.process.wait(30)
    with Trial(args.lab,args.server,files) as t:
        t.raw("gamerule minecraft:natural_health_regeneration false")
        t.install_clients(4)
        time.sleep(1.5)
        got=[t.ask(f"info {n}") for n in range(1,5)]
        add("restart",statuses=got,room=t.ask("state"))
        for i,value in enumerate(got,start=1):
            check(all(k in value for k in ("map=-","pending=false","mode=SURVIVAL","world=minecraft:overworld",
               "15=GOLD_BLOCK*13,36=CHAINMAIL_BOOTS*1,40=HEART_OF_THE_SEA*1","level=22","exp=0.34","absorb=6.5")),value)
            check(not journal(i).exists(),"not retired")
        check(actual,"journal removed before durable player save")
        check("ready=true" in t.ask("state"),"test arena no longer reusable")
if __name__=="__main__":perform(arguments(),test)
