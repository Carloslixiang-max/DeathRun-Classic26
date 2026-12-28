import pl.mrstudios.deathrun.harbor.SkyScene;
import pl.mrstudios.deathrun.harbor.SkyPath;
import static pl.mrstudios.deathrun.harbor.KiteRoute.Y;

/** Reads landing surfaces from the compiled voxel fields, no pre-authored route fixtures. */
class SkyIndex {
    public static void main(String[] args) {
        for(var c:SkyPath.values()) {
            var b=new SkyScene(c);
            System.out.println("scene "+c.id+" "+b.blocks()+" "+b.chunks()+" "+b.colors().size()+" "+c.warm().size());
            for(var l:c.path) {
                System.out.printf("leg %d %d %d %d %d%n",l.k(),l.x(),l.z(),l.dx(),l.dz());
                for(int d=0;d<=48;d++)for(int u=-4;u<=4;u++) {
                    int x=l.X(u,d),z=l.Z(u,d);
                    for(int j=l.Y(d)+5;j>=l.Y(d)-1;j--){
                        String m=b.at(x,j,z);
                        if(m.equals("air") || m.equals("barrier"))continue;
                        int p=0;
                        if(d>=18 && d<=28) {
                            p=1+l.k()*3+(d-18)/4;
                            if(m.equals("gold_block") || m.equals("ochre_froglight"))p=-p;
                        }
                        System.out.println(u+" "+d+" "+(Y+j+(m.contains("_slab")?.5:1.0))+" "+p);
                        break;
                    }
                }
            }
        }
    }
}
