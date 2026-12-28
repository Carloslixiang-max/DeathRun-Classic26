"""Finish, elimination and cancellation are distinct results."""
from race import *
def stats(t):return {n:t.ask(f"stats {n}") for n in t.clients}

def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        t.ask("lives 1")
        waiting=queue(t)
        before=stats(t)
        rs,ds,initial,info=launch(t)
        t.watch("state","barrier=0",11)
        for n in rs:
            line=t.ask(f"hit {n}")
            if "role=RUNNER" in line:time.sleep(1.12);line=t.ask(f"hit {n}")
            check("role=SPECTATOR" in line and "lives=0 " in line,line)
        end=t.watch("state","ENDING")
        t.watch("state","seats=0",18)
        outcome=stats(t)
        add("death_win",scores=outcome,runners=rs,deaths=ds,initial=initial,end=end)
        check(all(outcome[n]=="wins=1 losses=0" for n in ds),outcome)
        check(all(outcome[n]=="wins=0 losses=1" for n in rs),outcome)
        t.send("*",JOIN,.65)
        t.watch("state","seats=4 ")
        rs2,ds2,initial,info=launch(t)
        t.watch("state","barrier=0",11)
        t.raw("dr stop classic26-playtest")
        t.watch("state","seats=0",8)
        canceled=stats(t)
        add("canceled",scores=canceled,runners=rs2,deaths=ds2)
        check(outcome==canceled,"admin stop affected scores")
        t.send("*",JOIN,.63)
        t.watch("state","seats=4 ")
        rs3,ds3,initial,info=launch(t)
        t.watch("state","barrier=0",11)
        win=rs3[0]
        for z in (38,78,118,198):t.ask(f"jump {win} .5 201 {z}.5")
        t.watch(f"info {win}","role=SPECTATOR")
        t.send(win,"/dr leave",.5)
        for n in rs3[1:]:
            t.ask(f"hit {n}")
        t.watch("state","ENDING",8)
        t.watch("state","seats=0",19)
        result=stats(t)
        add("first_finisher_leaves",scores=result,first=win,runners=rs3,deaths=ds3)
        for n,v in result.items():
            check(n in outcome and number(v,"wins")==number(outcome[n],"wins")+int(n==win),v)
            check(number(v,"losses")==number(outcome[n],"losses")+int(n!=win),v)
        t.leave_clients()
        until(lambda:not t.ask("ids"),6)
    with Trial(args.lab,args.server,files) as t:
        t.install_clients(4)
        reboot=stats(t)
        add("scores_survive",scores=reboot)
        check(reboot==result,(reboot,result))
if __name__=="__main__":perform(arguments(),test)
