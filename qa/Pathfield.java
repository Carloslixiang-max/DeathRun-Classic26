import pl.mrstudios.deathrun.harbor.KiteRoute;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

/** Extract the actual compiled deck for the local two-runner motion test. */
class Pathfield {
    public static void main(String[] args) {
        var r=new KiteRoute();
        var pads=r.pads();
        for(int z=MIN_Z;z<=MAX_Z;z++)for(int x=MIN_X;x<=MAX_X;x++) {
            var t=r.tile(x,z);
            if(t==null)continue;
            int pad=t.pad()==null?0:(pads.indexOf(t.pad())+1)*(t.pad().fast()?-1:1);
            System.out.println(x+" "+z+" "+(Y+1+t.height())+" "+pad);
        }
    }
}
