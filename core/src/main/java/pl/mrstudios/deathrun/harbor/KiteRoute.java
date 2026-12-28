package pl.mrstudios.deathrun.harbor;

import java.util.*;
import static java.lang.Math.*;

/** The track is a single immutable height field. Gaps are air all the way down to the water. */
public final class KiteRoute {
    public static final int Y=104, SEA=Y-27, START=5, END=242;
    public static final int DEATH_X=11, DEATH_DECK=4;
    public static final String[] GATES={"风帆埠","碧瓦巷","山泉渡","花伞街","千灯台","摘星阁"};
    public static final int[] SCORE={3,5,7,9,11,16};
    public static final int MIN_X=-9, MAX_X=8;
    public static final int MIN_Z=-6, MAX_Z=252;
    public enum Effect { GAP, PUSH, EMBER, RISE, CRYSTAL, SURGE, TRAIL, SPARKS, GUARDIAN, SAND, MINES, DROP }
    public enum Form { QUAY, ROOF, RAFT, PARASOL, DRUM, STAR }
    public record Station(int n, int x, int start, Effect effect, String name) {
        public int end() { return start+3; }
        public int buttonZ() { return start; }
        public int left() { return x-4; }
        public int right() { return x+4; }
        public int low() {
            return switch(effect) {
                case GAP, EMBER, CRYSTAL, TRAIL, SAND, DROP -> 0;
                default -> 1;
            };
        }
        public int high() {
            return switch(effect) {
                case GUARDIAN, PUSH, RISE, SPARKS -> 3;
                default -> low();
            };
        }
    }
    public record Pad(int x,int z,int h,int span,int length,int section,Form form,boolean fast,boolean round) {}
    public record Tile(int height,int section,Pad pad,Station station,int lane) {}
    private final Tile[][] grid = new Tile[MAX_X-MIN_X+1][MAX_Z-MIN_Z+1];
    private final List<Pad> pads = new ArrayList<>();
    private final List<Station> stations = new ArrayList<>();
    private static final String[] TRAPS={"抽去跳板","横风","灼瓦","冲霄","碎冰","涨潮","火线","花火","灯灵","流沙","爆竹阵","落星"};
    public static String trapName(int index) {return index<0 || index>=TRAPS.length ? "机关" : TRAPS[index];}
    private static final int[] ENTER={0,-2,2,-2,2,-2};
    private static final int[] EXIT={-1,2,-2,1,-2,0};
    public Tile tile(int x,int z) {
        return x<MIN_X || x>MAX_X || z<MIN_Z || z>MAX_Z ? null : grid[x-MIN_X][z-MIN_Z];
    }
    public List<Station> stations() { return List.copyOf(stations); }
    public List<Pad> pads() { return List.copyOf(pads); }
    public static int gate(int i) { return 42+40*i; }
    public KiteRoute() {
        for(int z=MIN_Z;z<2;z++) walk(z,0,5,0,null);
        for(int stage=0;stage<6;stage++) {
            int z=2+40*stage;
            int from=ENTER[stage], to=EXIT[stage];
            var a=new Station(2*stage+1,from,z+10,Effect.values()[2*stage],TRAPS[2*stage]);
            var b=new Station(2*stage+2,to,z+29,Effect.values()[2*stage+1],TRAPS[2*stage+1]);
            stations.add(a); stations.add(b);
            // Solid approach, warning strip and clear run-out on both sides of a device.
            for(int d=0;d<=14;d++) {
                if ((stage==2 || stage==4 || stage==5) && d==6) continue;
                int x=round(from*max(0,min(1,(d-2)/6f)));
                walk(z+d,x,d<=3 ? 5 : 4,stage,d>=10 && d<=13 ? a : null);
            }
            for(int d=28;d<40;d++) {
                int x=round(to*max(0,min(1,(38-d)/4f)));
                walk(z+d,x,d>=37 ? 5 : 4,stage,d>=29 && d<=32 ? b : null);
            }
        }
        for(int z=END;z<=MAX_Z;z++) walk(z,0,5,5,null);

        // Broad route first, narrow course second. Each pair reunites before the next hazard.
        pad(0,-3,16,0,4,4,false,false); pad(0,-4,21,1,4,3,false,false); pad(0,-3,25,0,4,2,false,false);
        pad(0,2,17,0,2,3,true,false); pad(0,3,22,0,2,2,true,false); pad(0,2,26,0,2,2,true,false);

        pad(1,-3,16,1,4,3,false,false); pad(1,-1,20,2,4,3,false,false); pad(1,-2,24,1,4,3,false,false);
        pad(1,2,17,0,2,2,true,false); pad(1,4,21,0,2,2,true,false); pad(1,4,25,0,2,2,true,false);

        pad(2,3,16,0,4,3,false,false); pad(2,2,20,1,4,3,false,false); pad(2,0,24,0,4,3,false,false);
        pad(2,-2,17,0,2,3,true,false); pad(2,-4,22,0,2,2,true,false); pad(2,-4,26,0,2,2,true,false);

        pad(3,-3,16,1,5,5,false,true); pad(3,-2,22,1,5,5,false,true);
        pad(3,3,17,0,3,3,true,true); pad(3,3,22,0,3,3,true,true); pad(3,4,26,0,3,2,true,false);

        pad(4,3,16,1,5,3,false,true); pad(4,2,20,2,5,3,false,true); pad(4,0,24,1,5,3,false,true);
        pad(4,-2,17,0,2,2,true,false); pad(4,-3,21,0,2,2,true,false); pad(4,-4,25,0,2,2,true,false);

        pad(5,-4,16,1,3,3,false,false); pad(5,-2,20,2,3,3,false,false); pad(5,-3,24,1,3,3,false,false);
        pad(5,1,17,0,2,2,true,false); pad(5,3,21,0,2,2,true,false); pad(5,2,25,0,2,2,true,false);
    }
    private void walk(int z,int lane,int width,int section,Station station) {
        for(int x=lane-width;x<=lane+width;x++)
            put(x,z,new Tile(0,section,null,station,lane));
    }
    private void pad(int stage,int x,int d,int h,int span,int length,boolean fast,boolean round) {
        int z=2+stage*40+d;
        var p=new Pad(x,z,h,span,length,stage,Form.values()[stage],fast,round);
        pads.add(p);
        for(int i=0;i<span;i++) for(int j=0;j<length;j++) {
            if(round && (i==0 || i==span-1) && (j==0 || j==length-1)) continue;
            put(x+i-span/2,z+j,new Tile(h,stage,p,null,x));
        }
    }
    private void put(int x,int z,Tile cell) {
        if(tile(x,z)!=null)throw new IllegalStateException("Overlapping landings "+x+"/"+z);
        grid[x-MIN_X][z-MIN_Z]=cell;
    }
}
