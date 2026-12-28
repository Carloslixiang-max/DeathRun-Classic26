"""Cut power to this newly-created, marker-checked localhost process during a floor swap.
Do not use an existing server directory. Never accepts an external process id or host."""
from kite import *
from restart import who

def test(args,files,add):
    configure(args.lab,True,seconds=120,overrides="")
    folder=args.lab/"lab_primary/dimensions/sjrun/kite_port_v1"
    root=args.lab/"plugins/DeathRun"
    journal=root/"recovery"
    marker=folder/".sjrun-owner"
    owner=root/"kite-port.v1.owner"
    with Trial(args.lab,args.server,files) as t:
        init(t)
        pre=t.expect("kscan store","diff=0 ","entities={}")
        operators=queue_kite(t,4)[1]
        d=operators[0]
        t.client(d).look(90,-12)
        t.use(d,1,.23)
        floor=t.expect(f"block {d} 0 104 12","air")
        active=t.ask("kscan")
        check("ARMOR_STAND=1" in active,active)
        stamp=marker.read_bytes()
        check(stamp==owner.read_bytes(), "different registration")
        t.console("save-all flush","Saved the game",50)
        check(all((journal/(who(i)+".yml")).is_file() for i in range(1,5)),"missing restart record")
        add("swapped",before=pre,floor=floor,active=active,gate=t.ask(f"block {d} 0 105 5"))
        t.validate()
        check(t.process.poll() is None and t.process.pid!=os.getpid(),"not test-owned")
        t.process.kill()
        t.process.wait(30)
    with Trial(args.lab,args.server,files) as t:
        ready=init(t)
        check(marker.read_bytes()==stamp and stamp==owner.read_bytes(),"different uid")
        t.install_clients(4)
        time.sleep(1)
        keyframes=[]
        for i in range(1,5):
            field=t.expect(f"info {i}","pending=false","map=-","15=GOLD_BLOCK*13","36=CHAINMAIL_BOOTS*1",
                      "40=HEART_OF_THE_SEA*1","mode=SURVIVAL","world=minecraft:overworld","level=22")
            check(not (journal/(who(i)+".yml")).exists(),"snapshot not retired")
            keyframes.append(field)
        floor=t.expect("course kite-harbor 0 104 12","yellow_terracotta")
        gate=t.expect("course kite-harbor 0 105 5","barrier")
        frames=t.ask("kscan store")
        hooks=t.ask("hooks kite-harbor")
        add("recovered",room=ready,people=keyframes,gate=gate,floor=floor,world=frames,hooks=hooks)
        check("entities={}" in frames and not re.search("=[1-9]",hooks),frames)
        for index in range(3):
            t.send("*",ENTER,.5)
            another=t.watch(ROOM,"PLAYING",15)
            t.watch(ROOM,"barrier=0 ",10)
            active=t.expect("kscan","entities={TEXT_DISPLAY=7}")
            t.raw("dr stop "+COURSE)
            t.watch(ROOM,"seats=0 ",8)
            # Non-persistent gate labels are removed on the two-tick KiteGuard
            # pulse after the last visitor leaves. Blocks must already be back.
            immediate=t.expect("kscan","diff=0 ")
            check(immediate.endswith(("entities={}","entities={TEXT_DISPLAY=7}")),immediate)
            for n in range(1,5):
                t.expect(f"info {n}","pending=false","map=-","world=minecraft:overworld",
                         "15=GOLD_BLOCK*13","36=CHAINMAIL_BOOTS*1","40=HEART_OF_THE_SEA*1")
            time.sleep(.25)
            drained=t.expect("kscan","diff=0 ","entities={}")
            hooks=t.ask("hooks "+COURSE)
            check(not re.search("=[1-9]",hooks),hooks)
            add("playagain"+str(index+1),room=another,active=active,immediate=immediate,
                afterReturn=drained,hooks=hooks,world=t.ask("kite"))
    # Marker mismatch must fail closed without replacing a world or healing by deletion.
    owner.write_bytes(stamp+b"mismatch")
    with Trial(args.lab,args.server,files) as t:
        until(lambda:any("赛道与登记文件不匹配" in line for line in t.all_log),25,.15,"owner refused")
        absent=t.expect("kite","absent")
        t.expect(ROOM,"missing")
        t.install_clients(1)
        t.ask("give 1")
        t.send(1,ENTER,.4)
        safe=t.expect("info 1","15=GOLD_BLOCK*13","pending=false","map=-")
        check(marker.read_bytes()==stamp and owner.read_bytes()==stamp+b"mismatch","marker was rewritten")
        add("refused",world=absent,person=safe)
if __name__=="__main__":perform(arguments(),test)
