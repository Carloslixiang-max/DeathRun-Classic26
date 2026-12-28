"""Friends profile. Full queue, pre-start dropout, four consecutive draws and cancellation."""
from baseline import *

def configure(lab, harbor=False, minimum=2, seconds=90, lives=3, gather=3, barrier=3, overrides="classic26-playtest"):
    profiles=lab/"plugins/DeathRun"
    profiles.mkdir(exist_ok=True)
    (profiles/"friends.yml").write_text(
        f"format: 1\nharbor: {str(harbor).lower()}\nmaps: [{overrides}]\nminimum: {minimum}\n"
        f"gather: {gather}\nbarrier: {barrier}\nseconds: {seconds}\nlives: {lives}\n")

def test(args,files,add):
    configure(args.lab)
    with Trial(args.lab,args.server,files) as t:
        prep(t)
        check("minimum=2 max=8 lives=3 " in t.ask("state"),t.ask("state"))
        t.install_clients(4)
        for n in t.clients:t.ask(f"give {n}")
        t.send([1,2],JOIN,.53)
        armed=t.watch("state","PLAYING",10)
        t.send(2,"/dr leave",.33)
        paused=t.watch("state","WAITING",8)
        room=t.expect("info 1","role=UNKNOWN ","8=RED_BED","pending=true","mode=ADVENTURE")
        gone=t.expect("info 2","15=GOLD_BLOCK*13","pending=false")
        check("seats=1 " in paused,paused)
        add("dropout",armed=armed,paused=paused,remaining=room,other=gone)
        t.send(1,"/dr leave",.4)
        t.watch("state","seats=0",6)
        seen=set()
        for j in range(4):
            t.send("*",JOIN,.42)
            t.watch("state","PLAYING",9)
            game=t.watch("state","barrier=0 ",8)
            check("runners=3 deaths=1 " in game and 85<=number(game,"remaining")<=90,game)
            roles={n:t.ask(f"info {n}") for n in t.clients}
            d,=[n for n,v in roles.items() if "role=DEATH " in v]
            check(d not in seen,(seen,d))
            seen.add(d)
            for n,v in roles.items():
                if n!=d:check("lives=3 " in v and "role=RUNNER " in v,v)
            add(f"draw_{j+1}",room=game,operator=d)
            t.raw("dr stop classic26-playtest")
            t.watch("state","seats=0",8)
            for n in t.clients:
                t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13")
                t.expect(f"stats {n}","wins=0 losses=0")
        for n in range(5,10):t.connect(n);t.ask(f"give {n}")
        t.send(range(1,9),JOIN,.35)
        filled=t.watch("state","seats=8 ",6)
        t.send(9,JOIN,.2)
        after=t.expect("info 9","map=- ","pending=false","15=GOLD_BLOCK*13")
        full=t.watch("state","PLAYING",9)
        check("runners=6 deaths=2 " in full,full)
        add("capacity",before=filled,game=full,denied=after)
        t.raw("dr stop classic26-playtest")
        t.watch("state","seats=0",8)
        t.send([4,5],JOIN,.51)
        t.watch("state","PLAYING",9)
        pair=t.watch("state","barrier=0 ",8)
        check("runners=1 deaths=1 " in pair,pair)
        t.raw("dr stop classic26-playtest")
        t.watch("state","seats=0",8)
        for n in t.clients:t.expect(f"info {n}","pending=false","15=GOLD_BLOCK*13")
        add("pair",room=pair,final=t.ask("state"))
if __name__=="__main__":perform(arguments(),test)
