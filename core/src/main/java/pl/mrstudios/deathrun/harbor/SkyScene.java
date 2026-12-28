package pl.mrstudios.deathrun.harbor;

import java.util.*;
import static java.lang.Math.*;
import static pl.mrstudios.deathrun.harbor.SkyPath.*;

/**
 * Two bounded landscapes, cached as palette indices. No synchronous block builds or
 * world edits. All buffers have stopped changing before the generator sees them.
 */
public final class SkyScene {
    static final int LOW=-56,HIGH=98;
    static final String AIR="air", GOLD="gold_block", LIGHT="ochre_froglight", PALE="pearlescent_froglight",
            MINT="verdant_froglight", WHITE="smooth_quartz", IVORY="calcite", CLOUD="white_wool",
            FROST="snow_block", ICE="packed_ice", SKY="light_blue_stained_glass", GLASS="cyan_stained_glass",
            INDIGO="blue_terracotta", TWILIGHT="purple_terracotta", BLUE="blue_concrete", LAVENDER="purpur_block",
            INK="polished_blackstone_bricks", SLATE="deepslate_tiles", GRAY="polished_deepslate",
            SILVER="polished_diorite", JADE="dark_prismarine", TEAL="waxed_oxidized_cut_copper",
            CYAN="prismarine_bricks", AMBER="orange_stained_glass", HONEY="yellow_stained_glass",
            SUN="yellow_concrete", PETAL="pink_concrete", RUBY="red_concrete", GRAPE="purple_concrete",
            BARK="stripped_spruce_log", TREE="spruce_planks", PINE="spruce_leaves[distance=1,persistent=true]",
            MOSS="moss_block", LEAF="azalea_leaves[distance=1,persistent=true]",
            BLOOM="flowering_azalea_leaves[distance=1,persistent=true]", CHERRY="cherry_leaves[distance=1,persistent=true]",
            RAIL="dark_oak_fence", LINK="iron_chain", SPIKE="end_rod", ROSE="mangrove_planks",
            BRASS="waxed_cut_copper", SAND="smooth_sandstone", MARBLE="quartz_bricks", DARK="dark_oak_planks",
            FLAME="shroomlight", GLOW="sea_lantern", VINE="green_concrete", COOL="light_blue_concrete",
            WATER="water", BASE="tuff_bricks";
    static final int[] BOTH={-1,1};
    private final LinkedHashMap<String,Short> ids=new LinkedHashMap<>();
    private final Map<Long,short[]> chunks=new HashMap<>();
    private long active=Long.MIN_VALUE;
    private short[] buffer;
    private List<String> palette;
    public final SkyPath path;
    final boolean snow;
    final String trim,metal,stone,ink,lamp,floor,accent;
    public SkyScene(SkyPath path) {
        this.path=path;snow=path==BELLS;
        trim=snow?BLUE:TEAL; metal=snow?SLATE:JADE;
        stone=snow?SILVER:MARBLE; ink=snow?INDIGO:TWILIGHT;
        lamp=snow?GLOW:MINT;floor=snow?TREE:SAND;accent=snow?RUBY:PETAL;
        material(AIR);
        if(snow)new Snowline(this).compose();
        else new Celestial(this).compose();
        terraces(); track();
        if(snow)new Snowline(this).tram();
        palette=List.copyOf(ids.keySet());
    }
    public int chunks(){return chunks.size();}
    public List<String> colors(){return palette;}
    public long blocks(){
        long count=0;
        for(var v:chunks.values())for(short i:v)if(i!=0)count++;
        return count;
    }
    static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}
    short[] chunk(int x,int z){return chunks.get(key(x,z));}
    private short material(String name){
        var existing=ids.get(name);if(existing!=null)return existing;
        short n=(short)ids.size();ids.put(name,n);return n;
    }
    static int index(int x,int h,int z){return ((h-LOW)<<8)|((z&15)<<4)|(x&15);}
    public String at(int x,int h,int z){
        var c=chunk(x>>4,z>>4);
        return c==null||h<LOW||h>HIGH ? AIR : palette.get(c[index(x,h,z)]);
    }
    void put(int x,int h,int z,String block){
        if(h<LOW || h>HIGH)return;
        var id=key(x>>4,z>>4);
        if(active!=id || buffer==null){
            active=id;
            buffer=chunks.computeIfAbsent(id,k->new short[(HIGH-LOW+1)*256]);
        }
        buffer[index(x,h,z)]=material(block);
    }
    void pillar(int x,int y,int z,int top,String block){
        for(int k=y;k<=top;k++)put(x,k,z,block);
    }
    void box(int x,int y,int z,int X,int Y,int Z,String block) {
        for(int i=x;i<=X;i++)for(int j=z;j<=Z;j++)pillar(i,y,j,Y,block);
    }
    void ring(int x,int h,int z,int radius,int width,String block) {
        for(int u=-radius;u<=radius;u++)for(int d=-radius;d<=radius;d++){
            double dist=hypot(u,d);
            if(dist<radius+.5 && dist>=radius+.5-width)put(x+u,h,z+d,block);
        }
    }
    void disc(int x,int y,int z,int r,String block){ring(x,y,z,r,r+1,block);}
    static int r(double v){return (int)round(v);}
    void oval(int x,int h,int z,int rx,int ry,int rz,String block){
        for(int u=-rx;u<=rx;u++)for(int d=-rz;d<=rz;d++){
            double s=1-pow(u/(rx+.35),2)-pow(d/(rz+.35),2);
            if(s<0)continue;
            int height=(int)floor(sqrt(s)*(ry+.35));pillar(x+u,h-height,z+d,h+height,block);
        }
    }
    void line(int x,int h,int z,int X,int H,int Z,String block){
        int n=max(1,max(abs(x-X),max(abs(h-H),abs(z-Z))));
        for(int i=0;i<=n;i++){
            double v=i/(double)n;put(r(x+v*(X-x)),r(h+v*(H-h)),r(z+v*(Z-z)),block);
        }
    }
    static int pattern(int x,int y,int z){
        int hash=x*2770171 ^ y*7529719 ^ z*45935633;hash=(hash^hash>>>16)*0x489113;
        return (hash^hash>>>15)&0x7fffffff;
    }
    void island(int x,int h,int z,int rad,int depth){
        for(int i=-rad-2;i<=rad+2;i++)for(int j=-rad-2;j<=rad+2;j++){
            double dist=hypot(i,j),angle=atan2(i,j);
            double edge=rad+.7*sin(5*angle)+.9*cos(8*angle);
            if(dist>edge)continue;
            double f=1-dist/edge;
            int fall=3+(int)(depth*pow(f,.86))+pattern(x+i,h,z+j)%4;
            var rock=snow? (pattern(i,h,j)%3==0?GRAY:BASE):(pattern(i,h,j)%3==0?IVORY:"tuff");
            pillar(x+i,h-fall,z+j,h-2,rock);
            pillar(x+i,h-1,z+j,h,snow?FROST:MOSS);
            if(f<.14 && pattern(x+i,h,z+j)%7==1)pillar(x+i,h-fall-4,z+j,h-1,snow?ICE:LEAF);
        }
    }
    void beacon(int x,int h,int z){
        put(x,h,z,metal);put(x,h+1,z,GOLD);put(x,h+2,z,lamp);put(x,h+3,z,SPIKE);
    }
    void streamer(int x,int h,int z,int X,int H,int Z,int curve){
        int n=max(1,max(abs(X-x),abs(Z-z)));
        for(int i=0;i<=n;i++){
            double f=i/(double)n;
            int u=r(x+(X-x)*f),v=r(h+(H-h)*f-curve*sin(PI*f)),d=r(z+(Z-z)*f);
            put(u,v,d,RAIL);
            if(i%5==2){
                put(u,v-1,d,LINK);put(u,v-2,d,i%2==0?LIGHT:lamp);put(u,v-3,d,GOLD);
            }
        }
    }
    /** A cantilevered arrival gallery with a compass in the terrazzo, two covered belvederes. */
    void terraces(){
        island(0,-3,-27,19,25);
        box(-16,-3,-40,16,29,-10,AIR);
        for(int x=-16;x<=16;x++)for(int z=-39;z<=-10;z++){
            int a=abs(x),b=abs(z+25);
            if(a+b>25)continue;
            int edge=min(25-a-b,min(16-a,min(-10-z,z+39)));
            pillar(x,-4+(a+b)/6,z,2,stone);
            put(x,3,z,metal);
            String mat=edge==0?GOLD:edge==1?metal:edge==2?trim:stone;
            int radius=r(hypot(x,z+25));
            if(radius==10 || radius==6)mat=metal;
            if(radius==9 || radius==3)mat=GOLD;
            if(radius<9) {
                if(a==b || 3*min(a,b)+max(a,b)<9)mat=snow?"light_blue_terracotta":TEAL;
                if(x==0 || b==0)mat=lamp;
                if(a+b<=2)mat=LIGHT;
            }
            put(x,4,z,mat);
            if(edge==0){
                put(x,5,z,snow?"glass":GLASS);
                if((a+b)%5==0 && (a>=4 || z<-30))beacon(x,5,z);
            }
        }
        for(int s:BOTH){
            for(int z:new int[]{-34,-22,-14}){
                int x=12*s;
                disc(x,4,z,3,metal);
                for(int tx:BOTH)for(int tz:BOTH){
                    int X=x+tx*2,Z=z+tz*2;
                    pillar(X,5,Z,10,snow?BARK:WHITE);
                    put(X,6,Z,GOLD);put(X,10,Z,LIGHT);
                }
                for(int r=4;r>=1;r--)disc(x,15-r,z,r,(r&1)==0?trim:metal);
                put(x,10,z,PALE);put(x,9,z,LIGHT);beacon(x,15,z);
                for(int dx:BOTH)for(int dz:BOTH)put(x+3*dx,12,z+3*dz,GOLD);
            }
            streamer(12*s,15,-34,12*s,15,-22,2);
            streamer(12*s,15,-22,12*s,15,-14,2);
            for(int x=3;x<=8;x++){
                box(x*s,5,-34,x*s,5,-33,floor);
                put(x*s,6,-34,metal);
            }
        }
        streamer(-12,16,-34,12,16,-34,4);
    }
    void set(Leg leg,int u,int d,int h,String block){put(leg.X(u,d),h,leg.Z(u,d),block);}
    void up(Leg l,int u,int d,int low,int high,String m){pillar(l.X(u,d),low,l.Z(u,d),high,m);}
    /** Arches, spandrels and a hanging luminous tablet, with clear air over the lane. */
    void arch(Leg l,int d,boolean formal) {
        int h=l.Y(d);
        for(int sign:BOTH){
            for(int u=6;u<=8;u++){
                for(int v=-1;v<=1;v++){
                    up(l,sign*u,d+v,h-10,h+10,(u==7 || v==0)?stone:metal);
                    for(int k:new int[]{0,2,8,10})set(l,sign*u,d+v,h+k,(k==2 || k==8)?GOLD:trim);
                }
                if(u==7)for(int k=3;k<=7;k++)set(l,sign*u,d-1,h+k,k%2==0?lamp:accent);
            }
            for(int u=3;u<=5;u++)for(int k=10-max(0,u-3);k<=10;k++)
                set(l,u*sign,d,h+k,k==10?trim:LIGHT);
            beacon(l.X(7*sign,d),h+13,l.Z(7*sign,d));
            for(int k=0;k<(formal?8:4);k++){
                int size=max(0,2-k/2);
                for(int u=-size;u<=size;u++)for(int v=-size;v<=size;v++)
                    set(l,sign*7+u,d+v,h+12+k,k==0 || k==4 ?GOLD:k==1?metal:trim);
            }
            if(formal)beacon(l.X(sign*7,d),h+20,l.Z(sign*7,d));
        }
        for(int x=-8;x<=8;x++){
            for(int v=-1;v<=1;v++)set(l,x,d+v,h+12,metal);
            set(l,x,d,h+13,abs(x)%3==1?GOLD:trim);set(l,x,d,h+14,snow?FROST:LEAF);
            if(abs(x)>5)continue;
            set(l,x,d,h+9,abs(x)==5?lamp:GOLD);
            set(l,x,d,h+10,abs(x)==5?GOLD:ink);
            set(l,x,d,h+11,abs(x)==5?GOLD:ink);
            set(l,x,d,h+12,GOLD);
        }
        for(int u=-3;u<=3;u++)up(l,u,d,h+14,h+17-abs(u),abs(u)%2==0?trim:stone);
        beacon(l.x()+d*l.dx(),h+18,l.z()+d*l.dz());
    }
    void platform(Device b){
        Leg l=b.leg();int h=b.base()+DECK;
        int z=b.d()+1;
        for(int u=SIDE-1;u<=SIDE+5;u++)for(int v=-3;v<=3;v++){
            if((u==SIDE-1||u==SIDE+5)&&abs(v)==3)continue;
            int edge=min(min(u-SIDE+1,SIDE+5-u),3-abs(v));
            up(l,b.sign()*u,z+v,h-1-2*edge,h-1,edge%2==0?metal:stone);
            set(l,b.sign()*u,z+v,h,edge==0?trim:floor);
            if(edge==0 && u>=SIDE+1)set(l,b.sign()*u,z+v,h+1,GLASS);
        }
        for(int side:BOTH){
            beacon(l.X(b.sign()*(SIDE+4),z+3*side),h+1,l.Z(b.sign()*(SIDE+4),z+3*side));
            set(l,b.sign()*SIDE,z+side,h,LIGHT);
        }
        up(l,b.sign()*(SIDE+2),z,h-12,h-6,ink);
        set(l,b.sign()*(SIDE+2),z,h-13,lamp);
        set(l,b.sign()*SIDE,z,h,GOLD);
        set(l,b.sign()*SIDE,z,h+1,"stone_button[face=floor,facing=north,powered=false]");
    }
    /** Gold is a faster, two-block sprint. The broad route has a single empty row between landings. */
    void crossing(Leg l){
        int side=((l.k()+(snow?1:0))%2==0)?1:-1;
        for(int lane:BOTH){
            boolean fast=lane==side;
            for(int i=0;i<3;i++){
                int base=18+4*i;
                int mid=snow ? new int[]{3,2,3}[i] : new int[]{2,3,2}[i];
                if(l.k()%2==1)mid=5-mid;
                int height=l.Y(base)+(fast?0:(i==1?1:0));
                for(int d=0;d<(fast?2:3);d++)for(int a=0;a<(fast?2:4);a++){
                    int u=lane*(fast?mid+a:max(1,mid-1)+a);
                    int row=base+d;
                    boolean edge=d==0 || d==(fast?1:2) || a==0 || a==(fast?1:3);
                    String tile=fast ? (d==0?GOLD:LIGHT) : edge ? stone : snow?TREE:TEAL;
                    if(!fast && snow && (l.k()==0 || l.k()==4) && a==3)tile=ICE;
                    set(l,u,row,height,tile);
                    set(l,u,row,height-1,fast?BRASS:metal);
                    if(!fast && a==1 && d==1){
                        up(l,u,row,height-5,height-2,snow?ICE:LEAF);set(l,u,row,height-6,lamp);
                    }
                }
            }
        }
    }
    void tread(Leg l,int d){
        int h=l.Y(d),k=l.k();
        boolean cleared=d==16 || d==17 || d==29 || d==30;
        boolean trigger=d>=12&&d<=15 || d>=31&&d<=34;
        int w=d<=6 || d>=39?5:4;
        if(d>=42)w=6;
        for(int u=-w;u<=w;u++){
            int a=abs(u);
            String tile=a==w?metal : a==w-1 ? (d%4==0?lamp:trim)
                    : a==0 && d%3==0?stone:floor;
            if(snow && a<=2 && d>=8 && d<=38 && (k==1 || k==3))tile=ICE;
            if(snow && d<=6 && k==0 && a<=2)tile=a==0?"spruce_planks":"stripped_spruce_log";
            if(d==6 && l.k()>0)tile=a%2==0?lamp:metal;
            if(!snow && a<=2 && (d%6==1 || d%6==2))tile=IVORY;
            if(cleared)tile=a==w?metal:a==w-1?GOLD:stone;
            if(d==11 || d==30)tile=(u&1)==0?SUN:INK;
            if(trigger){
                var b=path.devices.get(2*k+(d>20?1:0));
                tile=switch(b.effect()){
                    case CRYSTAL->a==4?GLOW:SKY;
                    case SAND->a%2==0?SAND:"cut_sandstone";
                    case GAP,DROP->snow?IVORY:"bamboo_mosaic";
                    case EMBER,TRAIL->a%2==0?BRASS:"orange_terracotta";
                    default-> (d+u)%2==0?stone:(snow?ICE:CYAN);
                };
            }
            if(d==GATE || l.k()==0 && d==5)tile=a%2==0?GOLD:LIGHT;
            set(l,u,d,h,tile);
            if(!trigger) {
                set(l,u,d,h-1,metal);
                if(a==w)set(l,u,d,h-2,d%4==0?GOLD:trim);
                if(d>=0 && d<39 && d%8==0 && a==w)up(l,u,d,h-6,h-3,snow?ICE:LEAF);
            }
        }
        if((d==7 || d==35) && l.Y(d+1)>h){
            for(int u=-3;u<=3;u++)set(l,u,d,h+1,"smooth_quartz_slab[type=bottom,waterlogged=false]");
        }
        if(l.rise()==-1 && d==8)for(int u=-3;u<=3;u++)set(l,u,d,h+1,"smooth_quartz_slab[type=bottom,waterlogged=false]");
    }
    void track(){
        for(var l:path.path)for(int d=-6;d<=LEN+6;d++)for(int u=-8;u<=8;u++)
            up(l,u,d,l.Y(d)-10,l.Y(d)+24,AIR);
        for(var b:path.devices)for(int d=b.d()-3;d<=b.d()+5;d++)for(int u=9;u<=16;u++)
            up(b.leg(),u*b.sign(),d,b.base()-4,b.base()+13,AIR);
        for(var l:path.path){
            for(int d=l.k()==0?-6:-5;d<=LEN+6;d++){
                if(d>=18 && d<=28)continue;
                tread(l,d);
            }
            crossing(l);
        }
        for(var l:path.path){
            int h=l.Y(LEN);
            for(int u=-6;u<=6;u++)for(int d=LEN-5;d<=LEN+6;d++){
                set(l,u,d,h,abs(u)==6 || abs(d-LEN)==6?metal:stone);
                up(l,u,d,h-2,h-1,ink);
                if(hypot(u,d-LEN)<4.6)set(l,u,d,h,metal);
            }
            var next=l.k()<path.path.size()-1?path.path.get(l.k()+1):l;
            for(int k=-3;k<=3;k++){
                int x=l.X(0,LEN)+k*next.dx(),z=l.Z(0,LEN)+k*next.dz();
                put(x,h,z,k%2==0?LIGHT:GOLD);
                if(k>=0)for(int s:BOTH)put(x+s*(3-k)*next.dz(),h,z-s*(3-k)*next.dx(),GOLD);
                if(k==-3)for(int s:BOTH)put(x+s*next.dz(),h,z-s*next.dx(),lamp);
            }
            arch(l,GATE,l.k()==5);
            if(l.k()==0)arch(l,5,true);
            for(int side:BOTH){
                for(int d:new int[]{9,16,29,37}) {
                    int u=side*6;
                    up(l,u,d,l.Y(d)-9,l.Y(d)+1,metal);
                    put(l.X(u,d),l.Y(d)+2,l.Z(u,d),lamp);
                    put(l.X(u,d),l.Y(d)+3,l.Z(u,d),GOLD);
                }
                for(int v=0;v<=9;v++){
                    int d=19+v,u=side*7;
                    int q=r(sin(PI*v/9)*5);
                    set(l,u,d,l.Y(d)-7-q,trim);
                    if(v==4)beacon(l.X(u,d),l.Y(d)-6-q,l.Z(u,d));
                }
            }
        }
        for(var b:path.devices)platform(b);
        // The gate barrier is the only collision wall in the playable channel.
        for(int x=-5;x<=5;x++)pillar(x,1,5,6,"barrier");
    }
}
