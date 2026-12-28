"""Test callback ordering in the disposable instance. A second plugin asks to leave during entry."""
from baseline import *

def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        prep(t)
        t.install_clients(3)
        failures=[]
        for n,rule in ((1,"exit-mode"),(2,"exit-warp"),(3,"recall")):
            t.ask(f"give {n}")
            t.ask(f"flags {n}")
            time.sleep(.25)
            home=t.ask(f"loc {n}")
            t.expect(f"refuse {n} {rule}",rule)
            t.send(n,JOIN,.50)
            admitted=t.ask(f"info {n}")
            if rule=="recall":
                recalled=t.ask(f"recall {n}")
                if ("pending=true" not in recalled or "15=GOLD_BLOCK" in recalled
                    or "mode=ADVENTURE" not in recalled or "map=classic26-playtest" not in recalled):
                    failures.append((rule,"claimed"))
                t.send(n,"/dr leave",.43)
            else:
                recalled="-"
                if "map=-" not in admitted:failures.append((rule,"stale-user"))
            result=t.ask(f"info {n}")
            unchanged=t.ask(f"loc {n}")==home
            add(rule,admitted=admitted,recalled=recalled,returned=result,location=unchanged)
            if result.partition(" bag=")[-1]!="15=GOLD_BLOCK*13,36=CHAINMAIL_BOOTS*1,40=HEART_OF_THE_SEA*1":
                failures.append((rule,"extra-or-missing-item"))
            if not unchanged or any(p not in result for p in ("map=-","pending=false","mode=SURVIVAL","15=GOLD_BLOCK*13",
                    "40=HEART_OF_THE_SEA*1","level=22","absorb=6.5","god=true gravity=false collision=true","world=minecraft:overworld")):
                failures.append((rule,"return"))
        check(not failures,failures)
if __name__=="__main__":perform(arguments(),test)
