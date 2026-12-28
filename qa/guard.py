"""Equipment lag and conflicting event listeners. No server commands on a remote machine."""
from baseline import *
def test(args,files,add):
    with Trial(args.lab,args.server,files) as t:
        prep(t)
        t.install_clients(3)
        t.ask("gear 1")
        t.watch("info 1","limit=28.0 ")
        before=t.expect("health 1 27.5","hp=27.5")
        t.send(1,JOIN,.4)
        active=t.watch("info 1","limit=20.0 ")
        t.send(1,"/dr leave",0)
        late=t.watch("info 1","pending=false",8)
        check("hp=27.5 " in late and "limit=28.0 " in late and "39=IRON_HELMET" in late,late)
        add("equipment",original=before,active=active,late=late)
        for mode in ("cancel","move","mode"):
            n=2
            # These are separate fault scenarios. Space them so 15 player commands in
            # a few seconds do not trip Paper's spam limit when the lab falls behind.
            if mode!="cancel":time.sleep(5)
            t.ask(f"give {n}")
            loc=t.ask(f"loc {n}")
            t.send(n,JOIN,.41)
            t.expect(f"info {n}","mode=ADVENTURE","pending=true")
            t.expect(f"refuse {n} {mode}",mode)
            t.send(n,"/dr leave",.32)
            blocked=t.expect(f"info {n}","map=-","pending=true")
            t.send(n,"/gamemode creative",.18)
            t.send(n,JOIN,.22)
            t.expect(f"info {n}","map=-","pending=true")
            t.ask(f"refuse {n} pass")
            t.send(n,"/dr recover",.4)
            final=t.expect(f"info {n}","mode=SURVIVAL","pending=false","15=GOLD_BLOCK*13","limit=28","absorb=6.5")
            check(t.ask(f"loc {n}")==loc,(loc,t.ask(f"loc {n}")))
            expected=[l for l in t.errors if "Player snapshot restore failed for Lab02" in l and
                      ("teleport to saved location was rejected or redirected" in l or "game mode restoration was cancelled" in l)]
            check(len(expected)==1 and len(t.errors)==1,t.errors)
            add("interference_"+mode,expected=expected,blocked=blocked,final=final)
            t.errors.remove(expected[0])
        t.ask("give 3")
        t.ask("refuse 3 mode")
        t.send(3,JOIN,.45)
        returned=t.expect("info 3","map=-","pending=false","15=GOLD_BLOCK*13","mode=SURVIVAL")
        add("rejected_entry",returned=returned)
if __name__=="__main__":perform(arguments(),test)
