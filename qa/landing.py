"""Real Paper teleports on ordinary settlement, an administrative stop, and a stop mid-departure."""
from kite import *
import csv

def end(t,runners):
    for n in runners:
        outcome=t.ask(f"hit {n}")
        if "role=RUNNER" in outcome:
            time.sleep(1.16)
            outcome=t.ask(f"hit {n}")
        check("role=SPECTATOR" in outcome and "lives=0 " in outcome,outcome)
    return t.watch(ROOM,"ENDING",9)

def test(args,files,add):
    configure(args.lab,True,lives=1,seconds=145,overrides="")
    (args.lab/".measure").touch()
    with Trial(args.lab,args.server,files) as t:
        init(t)
        t.ask("mark setup")
        t.install_clients(8)
        for n in t.clients:t.ask(f"give {n}")
        for case in ("complete","forced","interrupt"):
            t.ask("departures off")
            t.ask("mark waiting")
            t.send("*",ENTER,.51)
            t.watch(ROOM,"seats=8 ")
            t.watch(ROOM,"PLAYING",15)
            t.watch(ROOM,"barrier=0 ",10)
            runners=[n for n in t.clients if "role=RUNNER " in t.ask(f"info {n}")]
            check(len(runners)==6,runners)
            if case!="forced":
                end(t,runners)
                time.sleep(.35)
            t.ask("mark "+case)
            t.ask("departures "+case)
            if case=="forced": t.raw("dr stop "+COURSE)
            t.watch(ROOM,"seats=0 ",15)
            t.watch(ROOM,"WAITING",5)
            time.sleep(.35)
            moves=t.expect("departures","returned=8 ","warps=8 ","internal=0 ",
                          "staff=1 " if case=="interrupt" else "staff=0 ")
            if case=="complete":check("frames=8 " in moves,moves)
            for n in t.clients:
                t.expect(f"info {n}","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13","40=HEART_OF_THE_SEA*1")
            add(case,trace=moves)
        t.ask("mark reopened")
        t.send(1,ENTER)
        t.watch(ROOM,"seats=1 ",6)
        time.sleep(.68)
        t.expect("info 1","map=kite-harbor","8=RED_BED","pending=true")
        t.send(1,"/dr leave")
        t.watch("info 1","pending=false",6)
        add("no_stale_exit",player=t.expect("info 1","map=-","15=GOLD_BLOCK*13"))
    rows=list(csv.DictReader((args.lab/"measured.csv").read_text().splitlines()))
    by=[]
    for row in rows:
        if row["label"]!="complete":continue
        remain=int(row["active"])
        if not by or remain!=by[-1][0]:by.append((remain,round(float(row["ms"]),3)))
    check([a for a,_ in by]==list(range(8,-1,-1)),by)
    add("per_tick",activeAndTickMs=by)

if __name__=="__main__":perform(arguments(),test)
