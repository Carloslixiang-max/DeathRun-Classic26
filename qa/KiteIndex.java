import pl.mrstudios.deathrun.harbor.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;
/** The offline guide uses the deck embedded in the compiled build. */
class KiteIndex {
    public static void main(String[] args) {
        var p=new KitePlan();
        System.out.println(p.blockCount()+" "+p.mapChunks()+" "+p.colors().size()+" "+END);
        for(int i=0;i<GATES.length;i++)
            System.out.println(GATES[i]+" "+SCORE[i]+" "+gate(i));
        for(var r:p.track.stations())
            System.out.println(r.n()+" "+r.name()+" "+r.left()+" "+r.right()+" "+r.start()+" "+r.end());
    }
}
