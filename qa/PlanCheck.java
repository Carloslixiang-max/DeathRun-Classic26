import pl.mrstudios.deathrun.harbor.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;
public class PlanCheck {
    public static void main(String[] args) {
        KitePlan plan=new KitePlan();
        int bad=0;
        for(int z=START+1;z<=END;z++)for(int x=MIN_X;x<=MAX_X;x++){
            var p=plan.track.tile(x,z);
            if(p==null) continue;
            for(int h=p.height()+1;h<=p.height()+4;h++) {
                String block=plan.at(x,h,z);
                if(!block.equals("air") && bad++<8)System.out.println("headroom "+x+","+h+","+z+" -> "+block);
            }
            if(p.station()!=null && p.station().low()==0) for(int h=-1;h>=-5;h--) {
                String block=plan.at(x,h,z);
                if(!block.equals("air") && bad++<8)System.out.println("blocked drop "+x+","+h+","+z+" -> "+block);
            }
        }
        for(var r:plan.track.stations()) if(!plan.at(DEATH_X,5,r.buttonZ()).startsWith("stone_button"))bad++;
        for(int g=-1;g<GATES.length;g++){
            int z=g<0 ? START : gate(g);
            int lintel=(g==-1 || g==5) ? 12 : 10;
            for(int h=lintel-1;h<=lintel;h++)for(int x=-2;x<=2;x++){
                if(!"black_concrete".equals(plan.at(x,h,z-3))||!"air".equals(plan.at(x,h,z-4))){
                    bad++;
                    System.out.println("obscured tablet "+g+" column "+x+" y "+h);
                }
            }
        }
        System.out.println("obstacles "+bad+" art "+plan.blockCount()+" palette "+plan.colors().size());
        if(bad!=0)throw new AssertionError();
    }
}
