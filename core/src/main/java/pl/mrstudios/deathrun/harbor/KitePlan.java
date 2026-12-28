package pl.mrstudios.deathrun.harbor;

import java.util.*;
import static java.lang.Math.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

/**
 * Paper-kite festival atop a coastal trading port. Geometry and palette are generated
 * without the Bukkit registry, the server thread or any external map/schematic.
 * Coordinates use deck level 0. The finalized columns are read-only during generation.
 */
public final class KitePlan {
    public static final int LOW=SEA-Y, HIGH=87;
    private static final String AIR="air", INK="polished_blackstone_bricks",
            CHARCOAL="deepslate_tiles", BRICK="deepslate_bricks", EDGE="polished_basalt",
            TEAL="dark_prismarine", JADE="waxed_oxidized_copper", JADE_TILE="waxed_oxidized_cut_copper",
            MINT="prismarine_bricks", PINE="spruce_planks", OAK="dark_oak_planks",
            BEAM="stripped_dark_oak_log", RED="red_concrete", VERMILION="stripped_mangrove_log",
            ROSE="mangrove_planks", CHERRY="cherry_planks", CRIMSON="red_nether_bricks",
            DRAGON="nether_wart_block", CORAL="red_terracotta", IVORY="white_concrete",
            LINEN="smooth_sandstone", PAPER="bone_block", GOLD="gold_block", RICE="birch_planks",
            AMBER="yellow_terracotta", BRASS="raw_gold_block", SATIN="orange_concrete",
            LIGHT="ochre_froglight", MOON="sea_lantern", PEARL="pearlescent_froglight",
            FILM="yellow_stained_glass", LAMP="shroomlight", ROPE="mangrove_fence",
            RAIL="dark_oak_fence", BLACK="black_concrete", SHADE="gray_concrete",
            LINK="iron_chain", POST="polished_blackstone_wall", END_ROD="end_rod",
            BAMBOO="bamboo_block", MOSAIC="bamboo_mosaic", SALT="calcite", CYAN="cyan_concrete",
            TURQ="warped_planks", CLOUD="white_wool", MOSS="moss_block", STONE="andesite",
            CRYSTAL="light_blue_stained_glass", SKY="light_blue_concrete", SEA_GLASS="cyan_stained_glass",
            LIGHT_WOOD="stripped_birch_log", OXIDE="waxed_exposed_cut_copper",
            IRON="polished_deepslate", CLAY="terracotta", BLUE="blue_terracotta", NAVY="blue_concrete",
            BLOOM="cherry_leaves[persistent=true,distance=1]", PINK="pink_concrete", BLUSH="pink_terracotta",
            PINE_TIPS="spruce_leaves[persistent=true,distance=1]", GREEN="azalea_leaves[persistent=true,distance=1]",
            IRIS="flowering_azalea_leaves[persistent=true,distance=1]";
    private static final String[] COLOR={SATIN,JADE_TILE,SKY,PINK,RED,"purple_concrete"};
    private static final String[] DARK={CORAL,TEAL,"blue_concrete","magenta_terracotta",CRIMSON,"purple_terracotta"};
    private static final String[] PALE={RICE,MINT,"packed_ice",CHERRY,ROSE,"purpur_block"};
    private final Map<String,Short> ids=new LinkedHashMap<>();
    private final List<String> palette=new ArrayList<>();
    private final Map<Long,short[]> chunks=new HashMap<>();
    private long active=Long.MIN_VALUE;
    private short[] cache;
    public final KiteRoute track;
    public KitePlan() {
        track=new KiteRoute();
        material(AIR);
        coast();
        town();
        horizon();
        stadium();
        runway();
        festival();
    }
    static long key(int x,int z) { return ((long)x<<32) | (z&0xffffffffL); }
    static int index(int x,int y,int z) { return ((y-LOW)<<8) | ((z&15)<<4) | (x&15); }
    short[] chunk(int cx,int cz) { return chunks.get(key(cx,cz)); }
    public List<String> colors() { return List.copyOf(palette); }
    public int mapChunks() { return chunks.size(); }
    public long blockCount() {
        long sum=0;
        for(var chunk:chunks.values()) for(short value:chunk) if(value!=0) sum++;
        return sum;
    }
    public String at(int x,int h,int z) {
        var c=chunk(x>>4,z>>4);
        return c==null || h<LOW || h>HIGH ? AIR : palette.get(c[index(x,h,z)]);
    }
    private short material(String id) {
        Short n=ids.get(id);
        if(n!=null) return n;
        if(palette.size()>=Short.MAX_VALUE)throw new IllegalArgumentException("Palette too large");
        short k=(short)palette.size();
        ids.put(id,k);palette.add(id);
        return k;
    }
    private void set(int x,int y,int z,String m) {
        if(y<LOW)return;
        if(y>HIGH)throw new IllegalStateException("Kite too high "+y);
        long key=key(x>>4,z>>4);
        if(active!=key) {
            active=key;
            cache=chunks.computeIfAbsent(key, ignored->new short[(HIGH-LOW+1)*256]);
        }
        cache[index(x,y,z)]=material(m);
    }
    private void box(int x0,int y0,int z0,int x1,int y1,int z1,String m) {
        for(int z=z0;z<=z1;z++) for(int x=x0;x<=x1;x++) for(int y=y0;y<=y1;y++) set(x,y,z,m);
    }
    private void pole(int x,int z,int bottom,int top,String m) { box(x,bottom,z,x,top,z,m); }
    private void line(int x,int y,int z,int a,int b,int c,String m) {
        int steps=max(1,max(abs(a-x),max(abs(b-y),abs(c-z))));
        for(int n=0;n<=steps;n++)
            set(x+round((a-x)*n/(float)steps),y+round((b-y)*n/(float)steps),z+round((c-z)*n/(float)steps),m);
    }
    private void oval(int x,int y,int z,double width,double height,double depth,String mat) {
        int w=(int)width,h=(int)height,d=(int)depth;
        for(int k=-d;k<=d;k++) for(int i=-w;i<=w;i++) for(int j=-h;j<=h;j++)
            if(sq(i/width)+sq(j/height)+sq(k/depth)<=1.002) set(x+i,y+j,z+k,mat);
    }
    private static double sq(double x){return x*x;}
    private static int grain(int x,int y,int z) {
        int a=x*1057883+y*15485863+z*1357681+47012141;
        a=(a^a>>>15)*0x2c1b3c6d;
        a=(a^a>>>12)*0x297a2d39;
        return (a^(a>>>15)) & 0x7fffffff;
    }
    private static String face(int dx,int dz) {
        return abs(dx)>abs(dz) ? dx<0?"west":"east" : dz<0?"north":"south";
    }
    private static String stair(String material,String facing,boolean top) {
        return material+"_stairs[facing="+facing+",half="+(top?"top":"bottom")+"]";
    }
    private static String rail(String material,boolean alongZ) {
        return material+(alongZ?"[north=true,south=true]":"[east=true,west=true]");
    }
    private static String slab(String material,boolean top){return material+"_slab[type="+(top?"top":"bottom")+"]";}
    private static String beam(String material,boolean alongZ){return material+(alongZ?"[axis=z]":"[axis=x]");}
    private void hanging(int x,int y,int z,int links) {
        pole(x,z,y-links+1,y,LINK);
        set(x,y-links,z,"lantern[hanging=true]");
    }
    private void lantern(int x,int y,int z,boolean big) {
        // y is the centre of a lit silk globe.
        if(big) {
            for(int k=-1;k<=1;k++) {
                String cloth=k==0?RED:DRAGON;
                for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++)
                    if(i*i+j*j<=(k==0?2:1)) set(x+i,y+k,z+j,cloth);
            }
            for(int sign:new int[]{-1,1}) {
                set(x+sign,y,z,LIGHT);set(x,y,z+sign,LIGHT);
                set(x,y+sign*2,z,AMBER);
            }
            set(x,y-3,z,ROPE);
            set(x,y-4,z,RED);
            set(x,y-5,z,END_ROD);
        } else {
            set(x,y+1,z,slab("mangrove",false));set(x,y,z,LAMP);
            set(x,y-1,z,slab("mangrove",true));set(x,y-2,z,"red_stained_glass_pane");
        }
    }

    // Ink-wash cliffs. Open a low saddle beside the quay.
    private void coast() {
        for (int side:new int[]{-1,1}) {
            for(int n=0;n<=12;n++) {
                int k=grain(side,n,26), z=-61+30*n+(k%15);
                int top=23+(k>>4)%27+(n%6==0?20:0);
                if(n==2) top=6;
                peak(side*(71+(k>>8)%21),z,top,17+k%9,22+k%6,k);
            }
        }
        for(int side:new int[]{-1,1}) for(int n=-2;n<=2;n++) {
            int k=grain(side,n,-6);
            if(n==0 && side>0)continue;
            peak(36*n,side<0?-100:312,31+(n*n*6)+k%19,21+k%6,17+k%7,k);
        }
        for(int[] r:new int[][]{
                {-50,-48,19,15,17},{54,-41,22,15,15},{-62,1,6,13,18},{53,17,10,17,14},
                {-46,58,15,14,14},{-42,87,33,17,18},{-33,105,23,14,11},
                {-58,117,43,14,17},{39,92,30,13,17},{53,113,16,16,16},{-47,148,7,13,19},
                {47,167,19,15,16},{-54,183,24,16,17},{-43,202,13,12,16},{-49,251,44,14,17},
                {54,240,41,16,17},{-53,272,17,14,21},{39,279,21,17,13}}) {
            peak(r[0],r[1],r[2],r[3],r[4],grain(r[0],1,r[1]));
        }
        waterfall(-42,85,28,1,12,6);waterfall(-33,104,20,1,10,4);
        waterfall(39,87,25,-1,10,5);waterfall(-47,253,36,1,12,4);waterfall(55,241,32,-1,14,4);
    }
    private void peak(int x,int z,int h,int w,int d,int k) {
        for(int i=-w-6;i<=w+6;i++) for(int j=-d-6;j<=d+6;j++) {
            double r=hypot(i/(double)w,j/(double)d)+.061*sin(.65*i+k)*cos(.46*j)+.035*cos(.66*j+k)+.09*sin(.25*(i+j));
            if(r>1.18) continue;
            int prof=grain((i+x)>>2,7,(j+z)>>2);
            int top=(int)round(h-(h-LOW)*pow(max(0,r-.16),2.65)+2.0*sin(i*.3+j*.36)+prof%5-2);
            for(int y=LOW;y<=top;y++) {
                int s=grain(x+i,y>>2,z+j);
                String m=y==top ? ((s&3)==0?GREEN:MOSS) :
                        y>=top-(1+prof%3) ? ((prof&1)==0?"mossy_cobblestone":"mossy_stone_bricks") :
                        y<LOW+4 ? (s%3==1?TEAL:"tuff") :
                        switch((prof%9+y/11+17)%9) {
                            case 0 -> SALT;
                            case 1 -> s%4==1?"diorite":"polished_andesite";
                            case 2,3 -> "tuff";
                            case 4 -> "cobblestone";
                            case 5 -> "light_gray_terracotta";
                            default -> STONE;
                        };
                if(y>LOW+1 && y<top-3 && (prof%7)==2)m=s%3==0?"mossy_cobblestone":"tuff_bricks";
                set(x+i,y,z+j,m);
            }
            if(top>LOW+6 && r<1.06 && grain(x+i,13,z+j)%97==1) {
                if(k%6==0)plum(x+i,top,z+j,4+prof%3);
                else pine(x+i,top,z+j,5+prof%6);
            }
        }
        pine(x,h-1,z,8+k%6);
    }
    private void waterfall(int x,int z,int h,int sign,int span,int width) {
        // Translucent cascades have no flowing-water ticks or spill into a trap.
        for(int k=-width;k<=width;k++) {
            int a=x+sign*(span-abs(k)/2);
            String base=k%4==0?SKY:k%2==0?SEA_GLASS:"blue_stained_glass";
            line(x,h,z+k,a,h-2,z+k,CRYSTAL);
            for(int y=h-2;y>=LOW;y--) {
                int edge=a+(int)(1.3*sqrt(h-y))*sign;
                set(edge,y,z+k,base);
                set(edge+sign,y,z+k,grain(y,k,z)%17==0?"white_stained_glass":CRYSTAL);
                if(abs(k)==width)set(edge,y,z+k,CRYSTAL);
            }
            oval(a+sign*8,LOW,z+k,3,1.5,1.8,"white_stained_glass");
        }
        for(int k=0;k<16;k++) {
            int a=x+sign*(span+7+grain(k,z,h)%7);
            oval(a,LOW,z-width+grain(k,x,z)%(2*width+1),1.6,.9,1.8,k%4==1?CLOUD:CRYSTAL);
        }
    }
    private void pine(int x,int y,int z,int height) {
        pole(x,z,y,y+height-1,"spruce_log");
        for(int d=height,rank=0;d>height/3;d-=2,rank++) {
            double width=min(3.7,1.25+rank*.91);
            int lean=(int)round(sin(rank*2.0+x));
            oval(x+lean,y+d,z,width,1.3,width*.86,PINE_TIPS);
            set(x,y+d,z,PINE_TIPS);
            if(rank==0)set(x,y+d+1,z,PINE_TIPS);
        }
    }
    private void plum(int x,int y,int z,int height) {
        int trunk=max(2,height/2);
        pole(x,z,y,y+trunk,"cherry_log");
        for(int j=0;j<6;j++) {
            double angle=1.93*j+x;
            int dx=round((float)(height*.52*cos(angle))),dz=round((float)(height*.58*sin(angle)));
            int top=y+height-j%3;
            line(x,y+trunk,z,x+dx,top-1,z+dz,"cherry_log");
            double w=max(2.3,height*.47);
            oval(x+dx,top,z+dz,w,1.7,w*.93,BLOOM);
            if(j%2==1)oval(x+dx,top-1,z+dz,w*.7,1,w*.88,IRIS);
            if(j%3==1) pole(x+dx,z+dz,top-3,top-2,BLOOM);
        }
        oval(x,y+height+1,z,height*.6,2,height*.5,BLOOM);
    }
    private void island(int x,int y,int z,int w,int d){
        for(int i=-w;i<=w;i++) for(int j=-d;j<=d;j++) {
            int b=min(w-abs(i),d-abs(j)), noise=grain(x+i,y,z+j);
            if(abs(i)>w-3 && abs(j)>d-3 && w-abs(i)+d-abs(j)<2)continue;
            String m=noise%6==0?"cracked_stone_bricks":noise%4==1?STONE:"stone_bricks";
            pole(x+i,z+j,LOW,y-3,b==0 && noise%4==0?"mossy_cobblestone":m);
            set(x+i,y-2,z+j,BRICK);set(x+i,y-1,z+j,"stone_bricks");
            set(x+i,y,z+j,b==0?INK:b==1?"polished_andesite":noise%4==0?"gravel":"smooth_stone");
            if(b==0 && (abs(i)==w?j:i)%5==0) {
                pole(x+i,z+j,LOW,y-1,EDGE);
                set(x+i,y,z+j,TEAL);
            }
        }
    }

    // A layered hipped roof with a gently rising corner, projecting ribs and a crest.
    private int roof(int x,int y,int z,int w,int d,int style) {
        boolean green=style%3==0, dark=style%3==1;
        String body=green?TEAL:dark?CHARCOAL:CRIMSON;
        String tile=green?JADE_TILE:dark?BRICK:ROSE;
        String stair=green?"dark_prismarine":dark?"deepslate_tile":"red_nether_brick";
        int rise=min(w,d), apex=y+rise*3/5;
        for(int i=-w;i<=w;i++) for(int j=-d;j<=d;j++) {
            int dx=w-abs(i), dz=d-abs(j), step=min(dx,dz);
            int lift=(dx+dz==0?2:dx+dz<=2?1:0);
            boolean rib=dx==dz, alongZ=dz>=dx;
            int h=y+step*3/5+lift;
            int run=alongZ?j:i;
            String inward=alongZ ? face(-i,0):face(0,-j);
            set(x+i,h-2,z+j,step==0 ? stair("dark_oak",inward,true) : BEAM);
            set(x+i,h-1,z+j,step==0?INK:step==1?ROSE:PINE);
            set(x+i,h,z+j,rib?INK:run%4==0?tile:body);
            if(rib) {
                set(x+i,h+1,z+j,step==0?GOLD:slab("polished_blackstone_brick",false));
                if(step==0) {
                    set(x+i,h+2,z+j,END_ROD);
                    set(x+i,h-3,z+j,AMBER);
                    hanging(x+i,h-4,z+j,1);
                }
            } else if(step==0 || (step+1)*3/5>step*3/5) {
                set(x+i,h+1,z+j,run%3==0?stair(stair,inward,false):slab(stair,false));
            }
            if (step==1 && run%3==0 && dx+dz>=5) {
                set(x+i,h-3,z+j,stair("mangrove",inward,true));
                set(x+i,h-2,z+j,AMBER);
            }
        }
        int e=max(0,w-d),f=max(0,d-w);
        box(x-e,apex+1,z-f,x+e,apex+2,z+f,INK);
        box(x-e,apex+3,z-f,x+e,apex+3,z+f,slab(stair,false));
        for(int side:new int[]{-1,1}) {
            int px=x+e*side,pz=z+f*side;
            set(px,apex+3,pz,GOLD);set(px,apex+4,pz,POST);set(px,apex+5,pz,END_ROD);
        }
        return apex;
    }
    private void facade(int x,int y,int z,int w,int dx,int dz,int height,boolean open,int style) {
        int nx=dz,nz=-dx;
        for(int u=-w;u<=w;u++) {
            int a=x+dx*u,b=z+dz*u;
            boolean col=abs(u)==w || (u+w)%4==0;
            int variant=grain(a,y,b)%3;
            for(int v=1;v<height;v++) {
                String mat=v==1?OAK:v==height-1?VERMILION:style==2?RICE:LINEN;
                if(col)mat=v==1?INK:v==height-2?AMBER:style==1?BEAM:VERMILION;
                else if(v>1 && v<height-1) {
                    if(open)mat=AIR;
                    else if(v<=height-2)mat=(u+w)%4==2 || v==height-2 ? variant==0?MOON:LIGHT : FILM;
                }
                set(a,y+v,b,mat);
                if(!col && (v==2 || v==height-2) && !open)
                    set(a+nx,y+v,b+nz,rail("dark_oak_fence",dx==0));
            }
            if(col) {
                set(a+nx,y+height-2,b+nz,stair("dark_oak",face(-nx,-nz),true));
                set(a+nx,y+height-1,b+nz,style%2==0?TEAL:BRICK);
            }
            if(!col && (u+w)%4==2 && !open) {
                pole(a+nx,b+nz,y+2,y+height-2,ROPE);
                if(variant==0)set(a+nx,y+1,b+nz,GREEN);
            }
            set(a+nx,y,b+nz,style==0?TEAL:CHARCOAL);
        }
    }
    private void hall(int x,int y,int z,int w,int d,int height,int style,boolean open) {
        box(x-w-1,y-1,z-d-1,x+w+1,y-1,z+d+1,INK);
        box(x-w-1,y,z-d-1,x+w+1,y,z+d+1,PINE);
        box(x-w+1,y+1,z-d+1,x+w-1,y+height-1,z+d-1,AIR);
        facade(x,y,z-d,w,1,0,height,open,style);facade(x,y,z+d,w,-1,0,height,open,style);
        facade(x-w,y,z,d,0,-1,height,open,style);facade(x+w,y,z,d,0,1,height,open,style);
        box(x-w-1,y+height,z-d-1,x+w+1,y+height,z+d+1,ROSE);
        for(int a:new int[]{-1,1}) for(int b:new int[]{-1,1}) {
            int px=x+a*w,pz=z+b*d;
            pole(px,pz,y+1,y+height,VERMILION);
            set(px,y+1,pz,IRON);set(px,y+height-1,pz,GOLD);
            set(px+a,y+height,pz+b,JADE_TILE);
            lantern(px+a*2,y+height-2,pz,false);
            if(open) {
                pole(px-a,pz-b,y+1,y+height,BEAM);
                set(px-a,y+height-2,pz-b,LIGHT);
            }
        }
        if(open) {
            for(int a:new int[]{-1,1}) {
                for(int i=-w+1;i<w;i++)set(x+i,y+1,z+a*d,rail(ROPE,false));
                for(int i=-d+1;i<d;i++)set(x+a*w,y+1,z+i,rail(ROPE,true));
            }
            lantern(x,y+height-3,z,true);
        }
    }
    private void pagoda(int x,int ground,int z,int width,int storeys,int style) {
        island(x,ground,z,width+4,width+4);
        int y=ground+1;
        for(int level=0;level<storeys;level++) {
            int w=max(2,width-(level+1)/2),h=level==0?7:5;
            hall(x,y,z,w,w,h,style,level==storeys-1 || level%3==1);
            int apex=roof(x,y+h+1,z,w+3,w+3,style);
            y+=h+5;
            if(level==storeys-1) {
                pole(x,z,apex+1,apex+8,POST);
                for(int r=0;r<3;r++) {
                    set(x,apex+2+2*r,z,GOLD);
                    if(r==0)for(int s:new int[]{-1,1}) {
                        set(x+s,apex+2,z,slab("dark_prismarine",false));
                        set(x,apex+2,z+s,slab("dark_prismarine",false));
                    }
                }
                set(x,apex+8,z,LIGHT);set(x,apex+9,z,END_ROD);
            }
        }
    }
    private void inn(int x,int ground,int z,int w,int d,int style) {
        island(x,ground,z,w+3,d+3);
        hall(x,ground+1,z,w,d,6,style,false);
        roof(x,ground+9,z,w+3,d+3,style);
        int side=-Integer.signum(x),px=x+side*(w+2);
        for(int j=-d;j<=d;j++) {
            String cloth=(j+d)%4<2?IVORY:style==2?JADE_TILE:RED;
            set(px,ground+6,z+j,cloth);set(px+side,ground+5,z+j,cloth);
            set(px+side*2,ground+5,z+j,cloth);
            if((j+d)%4==0) {
                pole(px+side*2,z+j,ground+1,ground+4,BEAM);
                set(px+side,ground+4,z+j,LIGHT);
            }
            set(px,ground+2,z+j,j%4==0?GOLD:PINE);
        }
    }

    private void town() {
        pagoda(-32,-6,-19,7,3,0);
        pagoda(36,-7,-12,6,3,1);
        pagoda(1,-2,-52,9,4,0);
        inn(43,-10,14,6,9,0);
        inn(-31,-12,26,7,8,1);
        for(int j=0;j<3;j++) {
            inn(-23-(j&1)*3,-4+j*3,43+17*j,6,6,j);
            inn(34+(j&1)*3,-6+j*3,39+18*j,6,7,(j+1)%3);
        }
        pagoda(-52,7,51,6,4,1);
        pagoda(62,8,66,6,4,0);
        pagoda(-42,29,86,4,2,0);pagoda(38,28,93,4,2,0);
        pagoda(-23,-9,130,6,3,2);
        for(int side:new int[]{-1,1}) {
            int x=side<0?-25:32;
            for(int j=0;j<3;j++) {
                int z=(side<0?148:126)+j*14;
                island(x,-4,z,8,7);plum(x,-3,z,9+j%3);
                plum(x-side*4,-2,z+3,6);
                parasol(x+side*2,9+j%3,z+3,5,j+2);
            }
        }
        pagoda(-34,-8,188,8,4,1); pagoda(32,-4,178,6,3,0);
        inn(-30,-6,211,6,9,0);inn(40,-8,203,8,8,1);
        pagoda(-32,-6,236,6,4,0);pagoda(36,-6,232,6,4,0);
        pagoda(0,1,270,10,5,0);
        for(int s:new int[]{-1,1}) {
            int x=s*19;
            inn(x,-3,261,5,7,2);
            plum(x,-1,251,10); pine(x+5*s,-5,254,16);
            plum(x+4*s,-6,-38,9);
        }
    }
    private void parasol(int x,int y,int z,int radius,int colour){
        pole(x,z,y-9,y,BEAM);
        for(int i=-radius;i<=radius;i++)for(int j=-radius;j<=radius;j++) {
            double r=hypot(i,j);
            if(r>radius+.19)continue;
            double u=(atan2(j,i)+PI)/PI*4;
            int h=y-(int)(r*.48);
            String silk=r>radius-.8?LINEN:abs(u-rint(u))*r<.5?DARK[colour%6]:
                    (int)u%2==0?COLOR[colour%6]:PALE[colour%6];
            set(x+i,h,z+j,silk);
            if(abs(u-rint(u))*r<.5)set(x+i,h-1,z+j,BEAM);
        }
        set(x,y,z,LIGHT);set(x,y+1,z,POST);set(x,y+2,z,GOLD);
    }
    private void junk(int x,int z,int length,int style) {
        int w=length/3;
        for(int j=-length;j<=length;j++) {
            double t=(double)j/length;
            int side=max(1,(int)round(w*sqrt(max(0,1-t*t))));
            int y=LOW+2+(int)(pow(abs(t),4)*3);
            for(int i=-side;i<=side;i++) {
                pole(x+i,z+j,LOW,y,abs(i)==side?BEAM:OAK);
                set(x+i,y,z+j,abs(i)==side?ROSE:PINE);
                if(abs(i)==side)set(x+i,y+1,z+j,rail(RAIL,true));
            }
        }
        for(int a:new int[]{-1,1}) {
            int b=z+a*(length/3),h=a>0?length*2+4:length*2;
            pole(x,b,LOW+2,LOW+h+3,BEAM);
            for(int j=0;j<h-8;j++) {
                int t=(int)(.33*j);
                int reach=max(2,w+2-t/2);
                int bulge=(int)round(2.15*sin(j*PI/(h-8)));
                int y=LOW+6+j;
                for(int i=-reach;i<=reach;i++) {
                    String m=j%4==0 ? OAK : abs(i)==reach?DARK[style] :
                            abs(i)*2+abs(j-(h-8)/2)<=w+1?COLOR[style]:LINEN;
                    set(x+i  ,y,b+bulge-i/3,m);
                }
            }
            for(int j=0;j<=6;j++) {
                set(x+j,LOW+h+3-j/4,b,RED);
                if(j<5)set(x+j,LOW+h+2-j/4,b,j==2?GOLD:RED);
            }
            lantern(x,LOW+5,z+a*(length-3),false);
        }
    }
    private void horizon() {
        junk(-19,6,12,4);junk(25,17,13,0);junk(27,114,9,1);
        junk(-19,172,10,3);junk(23,216,10,0);junk(-22,-46,11,1);
        for(int i=0;i<48;i++) {
            int x=(i%2==0?1:-1)*(42+grain(9,3,i)%49);
            int z=-68+grain(i,5,2)%373, y=28+grain(i,4,7)%30;
            double w=grain(i,4,6)%12+4;
            oval(x,y,z,w,.98,3.8,"white_stained_glass");
            oval(x+3,y+1,z,w*.68,1.2,2.6,CLOUD);
            oval(x+5,y+2,z,w*.41,1.6,2.6,CLOUD);
        }
    }

    private void stadium() {
        // Leave an unobstructed racing channel. Buildings can overhang only above this cut.
        box(-10,-9,-8,9,7,253,AIR);
        box(10,2,-8,16,12,253,AIR);
        gallery();
        for(int i=-1;i<6;i++) gatehouse(i<0 ? START : gate(i),max(0,i),i==-1 || i==5);
        arcade();
        // Foundations are set back below the falling threshold, except for the vertical supports.
        for(int z=0;z<=240;z+=10) {
            for(int side:new int[]{-1,1}){
                int x=side*6;
                pole(x,z,LOW,-10,EDGE);
                set(x,-11,z,INK);set(x,-10,z,LIGHT);
                line(x,-11,z,x+side*3,-7,z,BEAM);
                if(z%40==0) {
                    line(x,-13,z,x-side*5,-8,z,ROSE);
                    line(x,-16,z,x-side*5,-11,z,TEAL);
                }
            }
        }
    }

    private void gallery() {
        island(0,2,-24,16,14);
        box(-15,3,-37,15,3,-11,TEAL);
        for(int z=-37;z<=-11;z++)for(int x=-15;x<=15;x++) {
            int a=abs(x),b=abs(z+24);
            int r=(int)round(hypot(x,z+24));
            String floor=(x+z&1)==0?"smooth_quartz":SALT;
            if(a>7 || b>8)floor=(a+b)%4==0? "smooth_stone":STONE;
            if(a==14 || b==12 || a==8)floor=TEAL;
            if(a==15 || b==13)floor=CHARCOAL;
            if(r<=8) {
                floor=(r==8||r==6)?JADE_TILE:r==7?TEAL:r==5?LINEN:IVORY;
                if((a==0 || b==0 || a==b) && r>=5)floor=r==7?LIGHT:GOLD;
                if(a+b<=4)floor=a+b==4?AMBER:a+b==3?SATIN:a==0?ROSE:RED;
            }
            if(a==0 && z>-17)floor=z%2==0?LIGHT:AMBER;
            set(x,4,z,floor);
        }
        for(int side:new int[]{-1,1}) {
            for(int x=-15;x<=15;x++) {
                int z=-24+13*side;
                set(x,5,z,rail("mangrove_fence",false));
                if(abs(x)%5==0 && x!=0) {
                    set(x,5,z,INK);set(x,6,z,LIGHT);set(x,7,z,slab("dark_prismarine",false));
                }
            }
            for(int z=-36;z<=-12;z++)set(side*15,5,z,rail("mangrove_fence",true));
            for(int z:new int[]{-34,-25,-14}) {
                int x=side*12;
                box(x-1,5,z-1,x+1,5,z+1,BRICK);
                pole(x,z,5,13,VERMILION);
                set(x,6,z,INK);set(x,7,z,GOLD);
                for(int k:new int[]{-1,1}){
                    set(x+k,6,z,"potted_bamboo");
                    set(x,6,z+k,"potted_cherry_sapling");
                }
                if(z==-14) {
                    box(x-2,13,z,x+2,13,z,beam(BEAM,false));
                    set(x,14,z,TEAL);set(x,15,z,POST);set(x,16,z,END_ROD);
                    lantern(x-side*2,10,z,true);
                    pennant(x+side*2,12,z,side,0,6);
                } else {
                    roof(x,13,z,4,4,0);
                    lantern(x-side*2,10,z,false);
                }
            }
            plum(side*15,3,-32,11);plum(side*17,3,-18,9);
            for(int z=-30;z<=-19;z++) {
                int x=side*10;
                set(x,5,z,abs(z)%5==0?LIGHT:slab("mangrove",false));
                if(z%4==0) set(x+side,5,z,IRIS);
            }
        }
        // Rear pavilion open towards the start. The waiting and starting groups are never in the same lane.
        for(int i=-8;i<=8;i+=4)pole(i,-35,4,14,VERMILION);
        box(-9,13,-36,9,14,-34,ROSE);
        roof(0,15,-35,12,4,0);
        for(int x=-6;x<=6;x+=4)lantern(x,10,-35,true);
        for(int z=-38;z<=-11;z+=3) {
            set(-16,4,z,INK);set(16,4,z,INK);
            if(z%2==0) {
                hanging(-16,3,z,2);hanging(16,3,z,2);
            }
        }
    }

    private void pennant(int x,int y,int z,int dir,int style,int length) {
        int k=style%6;
        for(int j=0;j<length;j++)for(int i=0;i<3;i++) {
            if(j==length-1 && i==1)continue;
            int curl=(j+style)%8>=4?1:0;
            set(x+dir*i,y-j,z+curl,j==0?GOLD:j==length-2?AMBER:
                    j==2&&i==1?LIGHT:(i==1?COLOR[k]:DARK[k]));
        }
    }

    private void gatehouse(int z,int style,boolean large) {
        int h=large?12:10;
        for(int side:new int[]{-1,1}) {
            int x=side*7;
            box(x-1,LOW,z-1,x+1,-2,z+1,BRICK);
            box(x-1,-2,z-1,x+1,0,z+1,INK);
            pole(x,z,0,h,VERMILION);
            for(int k:new int[]{-1,1}) {
                pole(x,z+k,1,h-2,ROSE);
                set(x,1,z+k,EDGE);set(x,2,z+k,AMBER);set(x,4,z+k,COLOR[style]);
                set(x,7,z+k,GOLD);
                line(x,h-2,z+k,x-side*3,h,z+k,BEAM);
                set(x-side,h-2,z+k,stair("dark_oak",side<0?"west":"east",true));
                set(x-side,h-1,z+k,TEAL);
                set(x-side*2,h-1,z+k,AMBER);
            }
            pole(x,z,1,2,EDGE);set(x,3,z,GOLD);
            pole(x+side,z,1,h-2,INK);
            set(x+side,5,z,LIGHT);
            box(x-1,h-1,z-2,x+1,h-1,z+2,TEAL);
            box(x-2,h,z-2,x+2,h,z+2,beam(VERMILION,false));
            set(x,h-1,z-2,GOLD);
            // Raised brackets frame the running surface without narrowing it.
            lantern(x-side,h-3,z-2,false);pole(x-side,z-2,h-1,h,LINK);
            if(side<0)pennant(x+side*2,h-2,z,side,style,8);
        }
        box(-8,h-1,z-1,8,h-1,z+1,beam(BEAM,false));
        box(-9,h,z-1,9,h,z+1,beam(VERMILION,false));
        box(-9,h+1,z-1,9,h+1,z+1,TEAL);
        for(int i=-8;i<=8;i++) {
            set(i,h,z-1,(i%4==0)?GOLD:JADE_TILE);
            if(i%4==0)set(i,h-1,z-1,AMBER);
        }
        if(large || (style&1)==0)roof(0,h+2,z,10,3,style%2);
        else {
            box(-10,h+2,z-1,10,h+2,z+1,CHARCOAL);
            for(int s:new int[]{-1,1})roof(s*7,h+2,z,3,3,0);
            roof(0,h+2,z,4,2,1);
        }
        // Install the tablet after the eave. The central corbel used to cover
        // part of the middle glyph and clip the inscription at a runner's eye height.
        box(-3,h-2,z-3,3,h+1,z-3,BLACK);
        for(int i=-3;i<=3;i++) {
            set(i,h+1,z-3,abs(i)==3?GOLD:AMBER);set(i,h-2,z-3,abs(i)==3?GOLD:AMBER);
            if(abs(i)==3) {
                set(i,h,z-3,COLOR[style]);set(i,h-1,z-3,DARK[style]);
            }
        }
    }

    private void arcade() {
        // Operator skywalk. Copper balconies open over the course at each numbered station.
        for(int z=1;z<=244;z++) {
            int n=max(0,min(5,(z-2)/40));
            box(12,3,z,16,3,z,BEAM);
            box(12,4,z,16,4,z,ROSE);
            set(12,4,z,z%7==0?LAMP:OXIDE);
            set(13,4,z,z%4==0?CHERRY:PINE);
            set(14,4,z,z%4==0?CHERRY:PINE);
            set(15,4,z,OXIDE);set(16,4,z,INK);
            set(16,5,z,rail(RAIL,true));
            if(z<3 || z>=243) box(12,5,z,16,5,z,rail(RAIL,false));
            if(z%10==2){
                int top=z%40==2?13:9;
                pole(16,z,LOW,top,BEAM);
                pole(16,z,4,top-1,VERMILION);
                set(16,5,z,INK); set(16,6,z,GOLD);set(16,top,z,TEAL);
                line(16,0,z,12,3,z,BEAM);
                if(z%40==2) {
                    box(11,12,z,17,12,z,beam(VERMILION,false));
                    box(11,13,z,17,13,z,TEAL);
                    set(12,12,z,GOLD);hanging(11,11,z,2);
                    pennant(17,12,z,1,n,9);
                } else {
                    set(16,top+1,z,LIGHT);
                    set(16,top+2,z,slab("dark_prismarine",false));
                }
            }
            if(z%5==0)hanging(12,2,z,1);
        }
        for(var station:track.stations()) {
            int z=station.buttonZ();
            for(int d=-3;d<=5;d++)for(int x=10+(abs(d-1)==4?1:0);x<=15;x++) {
                set(x,2,z+d,stair("dark_oak","east",true));
                set(x,3,z+d,INK);
                String m=(x==10 || d==-3 || d==5)?AMBER:x<13?CRIMSON:ROSE;
                // A glass lip keeps a clear sightline to the nearest edge of the strip.
                if(x==10) {
                    if(d==-2 || d==4) m=LIGHT;
                    else {
                        set(x,2,z+d,AIR);set(x,3,z+d,AIR);
                        m=FILM;
                    }
                }
                if(x==11 && d==0)m=GOLD;
                if(x==12 && d==0)m=SATIN;
                if(x==13 && abs(d)==1)m=SATIN;
                set(x,4,z+d,m);
            }
            for(int d:new int[]{-3,5}) {
                set(11,5,z+d,BRICK);
                set(11,6,z+d,LIGHT);
                set(11,7,z+d,slab("dark_prismarine",false));
            }
            set(DEATH_X,5,z,"stone_button[face=floor,facing=west,powered=false]");
        }
    }

    private void runway() {
        for(int z=MIN_Z;z<=MAX_Z;z++)for(int x=MIN_X;x<=MAX_X;x++) {
            Tile t=track.tile(x,z);
            if(t==null)continue;
            int stage=t.section(),h=t.height(),offset=x-t.lane();
            boolean margin=track.tile(x-1,z)==null||track.tile(x+1,z)==null;
            if(t.pad()!=null) {
                Pad p=t.pad();
                int i=x-p.x(),j=z-p.z(),m=j-p.length()/2;
                boolean rim=margin || j==0 || j==p.length()-1;
                String top=switch(p.form()) {
                    case QUAY -> margin ? beam(BEAM,true) : i==0 ? MOSAIC : RICE;
                    case ROOF -> margin ? MINT : (j%2==0 ? TEAL : JADE_TILE);
                    case RAFT -> margin ? beam(BAMBOO,true) : beam("stripped_bamboo_block",true);
                    case PARASOL -> i==0 || m==0 ? IVORY : abs(i)==abs(m) ? PINK : BLUSH;
                    case DRUM -> rim?LINEN:abs(i)==1?ROSE:CORAL;
                    case STAR -> i==0 || m==0?PEARL:BLUE;
                };
                if(p.fast()) top=abs(i)==0?AMBER:GOLD;
                set(x,h,z,top);
                set(x,h-1,z,rim?DARK[stage]:BEAM);
                if(rim && !p.fast() && p.form()!=Form.RAFT) {
                    set(x,h-2,z,stage==4?CRIMSON:CHARCOAL);
                    set(x,h-1,z,m==0 || i==0 ? LIGHT:COLOR[stage]);
                }
            } else {
                String top=switch(stage) {
                    case 0 -> z%5==0?MOSAIC:grain(x,0,z)%4==0?"stripped_oak_log":"oak_planks";
                    case 1 -> x%2==0 ? MINT : JADE_TILE;
                    case 2 -> z%5==0?MINT:CRYSTAL;
                    case 3 -> x%3==0?CHERRY:"stripped_cherry_log";
                    case 4 -> z%4==0?PINE:ROSE;
                    default -> (x+z)%5==0?"purpur_block":"smooth_quartz";
                };
                if(margin) top=z%5==0?LIGHT:TEAL;
                else if(abs(offset)==3) top=DARK[stage];
                if(z<=START) {
                    top=abs(x)==5?INK:abs(x)==4?JADE_TILE:abs(x)<=1?ROSE:RICE;
                    if(z==START || z==START-1)top=(x+z&1)==0?IVORY:CHARCOAL;
                }
                if(z>=END+1)top=(x+z&1)==0?RICE:LINEN;
                if(offset==0 && z>START && z%5==0)top=MOON;
                // The two ends of each red-bordered rectangle are lit with striped warning tiles.
                if(t.station()!=null) {
                    var st=t.station();
                    boolean border=z==st.start() || z==st.end();
                    if(st.effect()==Effect.CRYSTAL)top=border?(x%2==0?"red_stained_glass":"orange_stained_glass"):CRYSTAL;
                    else if(abs(offset)==4)top=RED;
                    else if(border)top=x%2==0?AMBER:INK;
                    else top=abs(offset)%2==0?ROSE:OXIDE;
                }
                set(x,0,z,top);
                if(t.station()==null) {
                    if(stage!=2 || margin || abs(offset)==3)set(x,-1,z,margin?CHARCOAL:PINE);
                    if(z%5==2)set(x,-2,z,beam(BEAM,false));
                    if(margin && z%5==2)hanging(x,-3,z,1);
                }
            }
        }
        for(Pad p:track.pads()) {
            int x=p.x(),z=p.z()+p.length()/2,h=p.h();
            if(p.fast()) {
                pole(x,z,h-4,h-2,POST);set(x,h-3,z,LIGHT);
            } else {
                if(p.form()==Form.PARASOL || p.form()==Form.DRUM) {
                    pole(x,z,LOW,h-1,p.form()==Form.DRUM?VERMILION:BEAM);
                    for(int s:new int[]{-1,1}){
                        line(x,h-4,z,x+2*s,h-2,z,AMBER);
                        line(x,h-4,z,x,h-2,z+s,AMBER);
                    }
                } else {
                    for(int j:new int[]{0,p.length()-1})
                        box(x-p.span()/2,h-2,p.z()+j,x+(p.span()-1)/2,h-2,p.z()+j,beam(BEAM,false));
                    hanging(x,h-3,z,1);
                }
            }
        }
        for(int i=0;i<6;i++) {
            int pos=gate(i);
            for(int x=-5;x<=5;x++) {
                set(x,0,pos,(x&1)==0?GOLD:LIGHT);
                set(x,0,pos-1,abs(x)%2==0?IVORY:COLOR[i]);
                set(x,0,pos+1,abs(x)%2==0?COLOR[i]:IVORY);
            }
        }
        for(int x=-5;x<=5;x++)for(int j=1;j<=6;j++)set(x,j,START,"barrier");
        for(int x:new int[]{-5,5}) {
            for(int z=-6;z<START;z++) {
                set(x,1,z,rail(RAIL,true));
                if(z==-5 || z==1) {
                    pole(x,z,1,3,VERMILION);set(x,3,z,LIGHT);
                    set(x,4,z,slab("dark_prismarine",false));
                }
            }
            for(int z=END+3;z<=MAX_Z;z++)
                set(x,1,z,rail(RAIL,true));
        }
        box(-5,1,-6,5,1,-6,rail(RAIL,false));
        box(-5,1,MAX_Z,5,1,MAX_Z,rail(RAIL,false));
    }

    // Traditional forked swallow kites. Depth and sweep give the wings a changing
    // silhouette when the runner passes underneath or views them from the side walk.
    private void swallow(int cx,int y,int z,int style,int tilt) {
        String color=COLOR[style];
        for(int i=-17;i<=17;i++) {
            int x=abs(i);
            double f=x/17.0;
            int top=(int)round(4+8*pow(f,1.4));
            int bottom=(int)round(-4+3*f+11*pow(f,3));
            int delta=(int)round(i*tilt*.17);
            for(int j=bottom;j<=top;j++) {
                int depth=z+(int)round(4*f*f-.36*j);
                String cloth=(j==top || j==bottom || x==17)?BLACK:
                        j==top-1?AMBER:j==bottom+1?BLUE:
                        j==bottom+2?IVORY:j>=top-3?color:
                        ((x+2*j+45)%6<3?color:DARK[style]);
                set(cx+i,y+j+delta,depth,cloth);
                if(j==bottom+3 && x%4==2)set(cx+i,y+j+delta,depth-1,LIGHT);
            }
            if(x>3 && x<14) {
                int py=y+delta+top-3;
                line(cx+i,py,z+(int)(4*f*f)-1,cx+i,py+1,z+(int)(4*f*f)-2,IVORY);
            }
        }
        oval(cx,y,z,3.6,6.0,3.3,BLACK);
        oval(cx,y+1,z-2,2.6,4.2,2,IVORY);
        oval(cx,y+5,z-2,3.5,3.3,3.1,BLUE);
        oval(cx,y+4,z-4,3,1.8,2.2,RED);
        set(cx,y+6,z-5,GOLD);set(cx,y+5,z-6,AMBER);set(cx,y+5,z-7,GOLD);
        for(int side:new int[]{-1,1}) {
            set(cx+2*side,y+6,z-4,LIGHT);set(cx+2*side,y+5,z-5,INK);
            for(int t=1;t<=10;t++) {
                int x=cx+side*(1+(int)round(.59*t)), h=y-3-(int)round(.69*t);
                int a=z+(int)round(t*.9);
                int w=t>=9?0:1;
                box(x-w,h,a,x+w,h+1,a,BLACK);
                if(w>0)set(x,h,a,AMBER);
            }
            int px=cx+side*6,py=y-9,pz=z+9;
            for(int i=1;i<=38;i++) {
                int x=cx+side*(i/3+6)+(int)round(3.2*sin(i*.29));
                int h=max(14,y-10-(int)round(3*sin(i*.22))+(int)round(i*.13));
                int a=z+9+i;
                line(px,py,pz,x,h,a,color);
                line(px,py+1,pz,x,h+1,a,i%7==1?GOLD:IVORY);
                px=x;py=h;pz=a;
            }
        }
    }
    private void diamond(int x,int y,int z,int colour,int wide,int dir) {
        for(int i=-wide;i<=wide;i++) {
            int h=wide-abs(i);
            for(int d=-h-h/2;d<=h;d++) {
                boolean edge=d==-h-h/2 || d==h;
                String shade=edge?LINEN:i==0||d==0?GOLD: (d*i>0?DARK[colour]:COLOR[colour]);
                set(x+i,y+d,z+i*dir/2-d/4,shade);
            }
        }
        set(x,y,z-1,LIGHT);
        int px=x,py=y-wide-wide/2,pz=z+(wide+wide/2)/4;
        for(int j=1;j<=18;j++) {
            int a=x+dir*(int)(sin(j*.45)*2+j*.38);
            int h=py-(int)(1.6*sin(j*.2)+j*.41);
            line(px,j==1?py:py-(int)(1.6*sin((j-1)*.2)+(j-1)*.41),pz+j-1,a,h,pz+j,
                    j%4==0?GOLD:COLOR[colour]);
            px=a;
        }
    }
    private void mast(int x,int h,int z){
        int footing=h-1;
        while(footing>LOW && at(x,footing,z).equals(AIR)) footing--;
        if(footing==LOW) {
            pole(x,z,LOW,-1,EDGE);set(x,-1,z,INK);
            footing=-1;
        }
        pole(x,z,footing+1,h,VERMILION);
        if (h-3>footing) set(x,h-3,z,AMBER);
        set(x,h,z,GOLD); set(x,h+1,z,LIGHT);set(x,h+2,z,slab("dark_prismarine",false));
        set(x,h+3,z,END_ROD);
    }
    private void garland(int x,int y,int z,int width,int drop,int delta,int offset) {
        int ox=x,oy=y,oz=z;
        for(int u=1;u<=width;u++) {
            int a=x+u,h=y-(int)round(drop*sin(PI*u/width)),b=z+round(delta*u/(float)width);
            // Bent links must meet along faces. Diagonal fence segments otherwise
            // leave small, very visible breaks in the silhouette of every festoon.
            if(b!=oz) {
                set(ox,oy,oz,ROPE+"[west=true,"+(b>oz?"south":"north")+"=true]");
                set(ox,oy,b,ROPE+"[east=true,"+(b>oz?"north":"south")+"=true]");
            }
            if(h!=oy) set(a,oy,b,rail(ROPE,false));
            set(a,h,b,rail(ROPE,false));
            if((u+offset)%6==0 && u<width-1) {
                lantern(a,h-2,b,false);set(a,h-1,b,AMBER);
            }
            ox=a;oy=h;oz=b;
        }
        mast(x,y,z);mast(ox,oy,oz);
    }
    private void festival() {
        swallow(-18,26,14,4,1);
        swallow(22,28,55,1,-1);
        swallow(-16,28,136,3,1);
        swallow(1,32,222,0,-1);
        for(int i=0;i<15;i++) {
            int side=(i%2==1)?-1:1;
            diamond(side*(15+grain(i,7,5)%16),25+grain(i,2,9)%20,-24+19*i,
                    i%6,3+i%4,side);
        }
        garland(-16,17,-5,33,4,12,3);
        garland(-22,19,45,49,5,13,2);
        garland(-20,19,65,48,5,-12,5);
        garland(-20,21,130,47,6,9,5);
        garland(-18,22,156,44,5,-5,4);
        garland(-22,20,176,43,5,10,0);
        garland(-14,20,204,44,4,9,0);
        garland(-20,22,232,48,6,-12,4);
        for(int t=0;t<14;t++){
            int side=t%2==0?1:-1;
            int x=side*(20+grain(t,4,1)%17),z=158+grain(t,28,5)%48;
            int y=9+grain(t,4,0)%23;
            lantern(x,y,z,true);
            set(x,y+3,z,slab("dark_prismarine",false));
        }
        for(int x:new int[]{-12,12}) {
            for(int i=0;i<3;i++) {
                int z=253+i*4;
                int y=12+3*i;
                pole(x,z,LOW,y,VERMILION);
                line(x,y,z,x-(int)signum(x)*3,y,z,BEAM);
                lantern(x-(int)signum(x)*3,y-3,z,true);
            }
        }
        // Return a completely clear operator lane after adding suspended ornaments.
        box(12,5,4,15,8,242,AIR);
        // The button itself and edge lamps occupy x=11. Anchor points stay visible from x=13.
    }
}
