"""Calls the advertised entry point with no queue, then checks the original player."""
from rig import *
def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        t.raw('difficulty peaceful')
        t.install_clients(2)
        t.ask("give 1")
        before=t.ask("info 1")
        t.send(1,"/dr join lobby",.53)
        lobby=t.ask("info 1")
        t.back(1)
        t.send(1,"/dr leave",.56)
        outside=t.ask("info 1")
        t.ask("give 2")
        t.send(2,"/deathrun join leave",.49)
        alias=t.ask("info 2")
        add("outside",before=before,lobby=lobby,leave=outside,alias=alias)
        for line in (lobby,outside):check(re.search(r"spot=\S+",before)[0]==re.search(r"spot=\S+",line)[0],line)
        for value in (lobby,outside,alias):
            for token in ("mode=SURVIVAL","limit=28.0","absorb=6.5","15=GOLD_BLOCK*13","36=CHAINMAIL_BOOTS*1","40=HEART_OF_THE_SEA*1","pending=false"):
                check(token in value,value)
if __name__=="__main__":perform(arguments(),test)
