"""An old configuration, unmounted sign and incorrect arena binding must not mutate the main world."""
from rig import *

def test(args,files,add):
    dr=args.lab/"plugins/DeathRun";dr.mkdir(exist_ok=True)
    files_= {
      "language.yml":"# preserve owner language\nchinese-text-revision: 1\narena-roles-runner-name: 守灯人\n",
      "config.yml":"# preserve custom \narena-max-players: 13\n",
      "signs.yml":"""# secondary world intentionally absent
other-plugin-note: owner-setting
signs:
  9:
    id: 88
    type: JOIN
    map-id: legacy-course
    world: absent_world
    x: 120
    y: 60
    z: 405
    hint: preserve-me
""",
      "map.yml":"""# misconfigured world, cannot become an arena
maps:
- id: legacy-course
  name: Unrelated
  world: lab_primary
  arena-start-barrier-blocks:
  - world: lab_primary
    x: 4.0
    y: -56.0
    z: 3.0
    yaw: 0.0
    pitch: 0.0
  arena-start-barrier-restore-materials: [BARRIER]
  arena-setup-enabled: false
- id: invalid-missing
  name: Absent
  world: absent_world
  arena-setup-enabled: false
"""}
    for name,val in files_.items():(dr/name).write_text(val)
    def unchanged():
        return [n for n,s in files_.items() if (dr/n).read_bytes()==s.encode("utf-8")]
    def check_primary(t):
        return t.expect("original","managed=false","autosave=true","mobs=true","barrier=AIR","name=守灯人","rooms=0")
    with Trial(args.lab,args.server,files) as t:
        primary=check_primary(t)
        t.install_clients(2)
        t.ask("give 1")
        t.send(1,"/dr join legacy-course",.5)
        report=t.expect("info 1","world=minecraft:overworld","pending=false","15=GOLD_BLOCK*13")
        t.raw("dr reload")
        time.sleep(.75)
        again=check_primary(t)
        add("outside_world",before=primary,reload=again,player=report,unchanged=unchanged())
        check(len(unchanged())==4,(unchanged(),"unexpected config write"))
    add("first_shutdown",unchanged=unchanged())
    check(len(unchanged())==4,"a file changed after stop")
    with Trial(args.lab,args.server,files) as t:
        primary=check_primary(t)
        new=t.expect("labboard add","new=89")
        board=dr/"signs.yml"
        def preserves():return all(token in board.read_text() for token in ("preserve-me","absent_world","legacy-course","owner-setting"))
        check(preserves() and "AUTOJOIN" in board.read_text(),"unloaded signs erased")
        removed=t.expect("labboard remove","removed=true")
        check(preserves() and "AUTOJOIN" not in board.read_text(),"lost old board when removing another sign")
        add("reboot_and_edit",primary=primary,sign_added=new,sign_removed=removed,unloaded_kept=preserves())
    check(len(unchanged())==3 and preserves(),"unintended changes after edited shutdown")
    check(not (args.lab/"lab_primary/dimensions/minecraft/absent_world").exists(),"missing map generated")
    add("second_shutdown",unchanged=unchanged(),sign_data_kept=preserves())
if __name__=="__main__":perform(arguments(),test)
