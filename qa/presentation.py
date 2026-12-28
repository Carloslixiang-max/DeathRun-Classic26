"""Check the actual Paper sidebar, eight simultaneous positions, and out-of-game recipe book."""
from kite import *
def test(args,files,add):
    configure(args.lab,True,lives=10,gather=8,seconds=240,barrier=5,overrides="")
    with Trial(args.lab,args.server,files) as t:
        init(t)
        t.install_clients(8)
        time.sleep(.5)
        baseline={n:t.ask(f"book {n} remember") for n in t.clients}
        t.send("*",ENTER,.79)
        t.watch(ROOM,"seats=8 ")
        spots=[t.ask(f"info {n}").partition("spot=")[-1].split()[0] for n in t.clients]
        lobby=t.watch("hud 2","8 / 8",4) if args.fixed else t.ask("hud 2")
        add("lobby",places=spots,book=baseline,sidebar=lobby)
        t.watch(ROOM,"PLAYING",15)
        t.watch(ROOM,"barrier=0 ",10)
        status={n:t.ask(f"info {n}") for n in t.clients}
        runner=next(n for n in status if "role=RUNNER " in status[n])
        operator=next(n for n in status if "role=DEATH " in status[n] and "choice=1 " in t.ask(f"trap {n}"))
        time.sleep(1)
        first=t.ask(f"hud {runner}")
        view=t.ask(f"hud {operator}")
        t.use(operator,1,.18)
        time.sleep(1.03)
        second=t.ask(f"hud {runner}")
        activated=t.ask(f"hud {operator}")
        add("playing",runner=first,operator=view,next=second,cooldown=activated)
        t.raw("dr stop "+COURSE)
        t.watch(ROOM,"seats=0",10)
        time.sleep(.57)
        after={n:t.ask(f"book {n}") for n in t.clients}
        add("outside",books=after)
        for n in t.clients:t.expect(f"hud {n}","panel=none")
        if args.fixed:
            check(len(set(spots))==8,spots)
            check("name=纸鸢港  /  死神跑酷" in lobby and "rows=8 visible=8 " in lobby,lobby)
            for item in first,second,activated,view:
                check("numbers=hidden" in item and "rows=9 visible=9 " in item,item)
            check("抽去跳板" in view and "冷却" in activated,(view,activated))
            check("风帆埠" in first and "在跑" in second,(first,second))
            check(first.split()[0]==second.split()[0] and activated.split()[0]==view.split()[0],"recreated scoreboard")
            check(after==baseline,after)
if __name__=="__main__":perform(arguments(lambda p:p.add_argument("--fixed",action="store_true")),test)
