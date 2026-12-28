import pl.mrstudios.deathrun.harbor.KiteRoute;
import java.util.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;
/** CPU-only proof for block-centre paths, not a client physics test. */
public class RouteCheck {
    record Foot(int x,int z) {}
    public static void main(String[] args) {
        var plan=new KiteRoute();
        if(plan.stations().size()!=12) throw new AssertionError();
        for (int scene=0;scene<GATES.length;scene++) {
            int start=2+40*scene, end=gate(scene);
            for (boolean fast : List.of(false,true)) {
                var todo=new ArrayDeque<Foot>(); var seen=new HashMap<Foot,Foot>();
                var first=new Foot(0,start); var last=new Foot(0,end);
                todo.add(first);seen.put(first,first);
                while(!todo.isEmpty()) {
                    var p=todo.removeFirst();
                    if(p.equals(last)) break;
                    int y=plan.tile(p.x,p.z).height();
                    for(int dx=-3;dx<=3;dx++) for(int dz=0;dz<=3;dz++) {
                        var q=new Foot(p.x+dx,p.z+dz);
                        if(q.z>end || seen.containsKey(q))continue;
                        var tile=plan.tile(q.x,q.z);
                        if(tile==null || tile.pad()!=null && tile.pad().fast()!=fast)continue;
                        int dy=tile.height()-y;
                        if(dy>1 || dy< -2) continue;
                        // Max one block up, 2 cells forward, or 3 at equal/down height.
                        int d=dx*dx+dz*dz;
                        if(d>(dy>0 ? 5 : 10)) continue;
                        todo.add(q);seen.put(q,p);
                    }
                }
                if(!seen.containsKey(last)) throw new AssertionError("unreachable "+GATES[scene]+" "+fast);
                var touched=new HashSet<Pad>(); int jumps=0;
                for(var p=last;!p.equals(first);p=seen.get(p)) {
                    var t=plan.tile(p.x,p.z);
                    if(t.pad()!=null)touched.add(t.pad());
                    if(p.z-seen.get(p).z>=2)jumps++;
                }
                int n=scene;
                if(touched.size()!=plan.pads().stream().filter(p->p.section()==n && p.fast()==fast).count())
                    throw new AssertionError("skipped "+scene+"/"+fast);
                System.out.println(GATES[scene]+" "+(fast?"inner":"broad")+" "+touched.size()+" pads reachable");
            }
        }
    }
}
