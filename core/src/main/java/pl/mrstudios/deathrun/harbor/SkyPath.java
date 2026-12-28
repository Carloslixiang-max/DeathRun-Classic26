package pl.mrstudios.deathrun.harbor;

import static java.lang.Math.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.Effect.*;
import java.util.*;

/** Track-local +d means forward, +u to a runner's left. No Bukkit state in the blueprints. */
public enum SkyPath {
    BELLS("frost-bells","frost_bells_v1","霜钟天梯","雪岭钟声","SSENNE",
            "松针站/冰川桥/风琴廊/月桂堡/霜雪港/极光钟楼",
            "冰裂/横风/断桥/雪崩/飞泉/寒焰/暗雷/风暴/浮雪/冲霄/落晶/雪怪",
            CRYSTAL,PUSH,GAP,DROP,SURGE,EMBER,MINES,PUSH,SAND,RISE,CRYSTAL,GUARDIAN),
    DIAL("orrery","orrery_v1","星盘花园","天穹花会","SSEENW",
            "月桂阶/晴雨亭/虹膜桥/水晶温室/萤火台/黄金星盘",
            "花雨/落藤/流沙/花火/落星/回潮/风神/火舌/流萤/旋风/碎玉/星落",
            SPARKS,GAP,SAND,EMBER,RISE,SURGE,GUARDIAN,TRAIL,MINES,PUSH,CRYSTAL,DROP);

    static final int LEN=48, GATE=40, DECK=4, SIDE=10;
    public final String id, slug, title, festival;
    public final List<String> names, tools;
    public final List<Leg> path;
    public final List<Device> devices;
    final int top;

    public static SkyPath byId(String id) {
        for (var c:values()) if(c.id.equals(id))return c;
        return null;
    }
    public record Grid(int x,int z) {}
    public record Leg(int k,int x,int z,int dx,int dz,int h,int rise) {
        public int X(int u,int d) {return x+dz*u+dx*d;}
        public int Z(int u,int d) {return z-dx*u+dz*d;}
        public int Y(int d) {
            if (rise==2) return h+(d>=8?1:0)+(d>=36?1:0);
            return h+(d>=8?rise:0);
        }
        public float yaw() {return dx==0 ? dz>0?0:180 : dx<0?90:-90;}
        public double along(double xx,double zz){return (xx-x-.5)*dx+(zz-z-.5)*dz;}
        public double across(double xx,double zz){return (xx-x-.5)*dz-(zz-z-.5)*dx;}
    }
    public record Device(Leg leg,int n,int d,int sign,KiteRoute.Effect effect) {
        public int bx(){return leg.X(sign*SIDE,d+1);}
        public int bz(){return leg.Z(sign*SIDE,d+1);}
        public int by(){return leg.Y(d)+DECK+1;}
        int base(){return leg.Y(d);}
        int bottom(){return switch(effect){case GAP, EMBER, CRYSTAL, TRAIL, SAND, DROP->0; default->1;};}
        int high(){return switch(effect){case GUARDIAN,PUSH,RISE,SPARKS->3;default->bottom();};}
        boolean meets(int x,int y,int z) {return x==bx() && y==by() && z==bz();}
        boolean onDeck(double x,double y,double z) {
            double side=sign*leg.across(x,z);
            return side>=8.9 && side<15.95 && abs(leg.along(x,z)-d-1)<4.4
                    && y>by()-2 && y<by()+7;
        }
    }
    SkyPath(String id,String slug,String title,String festival,String course,String names,String tools,KiteRoute.Effect... hazards){
        this.id=id; this.slug=slug; this.title=title; this.festival=festival;
        this.names=List.of(names.split("/"));this.tools=List.of(tools.split("/"));
        List<Leg> road=new ArrayList<>();
        List<Device> controls=new ArrayList<>();
        int x=0,z=0,h=0;
        for(int k=0;k<course.length();k++) {
            char c=course.charAt(k);
            int dx=c=='E'?1:c=='W'?-1:0, dz=c=='S'?1:c=='N'?-1:0;
            int rise=id.equals("frost-bells") ? 2 : new int[]{1,1,0,-1,0,1}[k];
            Leg leg=new Leg(k,x,z,dx,dz,h,rise);
            road.add(leg);

            x+=dx*LEN; z+=dz*LEN; h+=rise;
        }
        // On an elbow both consoles face in from the outside. Placing both on the
        // inside would merge opposite balconies and overwrite the next control.
        for(var leg:road)for(int d:new int[]{12,31}){
            int i=leg.k()-(d==12?1:0);
            int sign=1;
            if(i>=0 && i+1<road.size()) {
                var a=road.get(i);var b=road.get(i+1);
                if(a.dz*b.dx-a.dx*b.dz>0)sign=-1;
            }
            controls.add(new Device(leg,controls.size(),d,sign,hazards[controls.size()]));
        }
        if(road.size()!=6 || controls.size()!=12 || this.names.size()!=6 || this.tools.size()!=12)
            throw new IllegalArgumentException("Incomplete course");
        path=List.copyOf(road); devices=List.copyOf(controls); top=h;
    }
    public int face(Leg leg) {
        return leg.k+1<path.size() ? Math.round(path.get(leg.k+1).yaw()) : Math.round(leg.yaw());
    }
    public Device at(int x,int y,int z) {
        for(var b:devices) if(b.meets(x,y,z))return b;
        return null;
    }
    public boolean balcony(double x,double height,double z) {
        for(var b:devices) if(b.onDeck(x,height,z))return true;
        return false;
    }
    public boolean race(double x,double y,double z) {
        for(var leg:path) {
            double d=leg.along(x,z),u=leg.across(x,z);
            if(d < -7 || d>LEN+7 || abs(u)>7.4)continue;
            int floor=leg.Y((int)floor(d+.5));
            if(y>=floor-1 && y<floor+17)return true;
        }
        return false;
    }
    public List<Grid> warm() {
        var chunks=new LinkedHashSet<Grid>();
        for(int z=-39;z<=-7;z++)for(int x=-16;x<=15;x++)chunks.add(new Grid(x>>4,z>>4));
        for(var leg:path)for(int d=-6;d<=LEN+6;d++)
            for(int u=-7;u<=7;u++)chunks.add(new Grid(leg.X(u,d)>>4,leg.Z(u,d)>>4));
        for(var control:devices)for(int d=control.d()-2;d<=control.d()+4;d++)
            for(int u=9;u<=15;u++)chunks.add(new Grid(control.leg.X(u*control.sign,d)>>4,control.leg.Z(u*control.sign,d)>>4));
        return List.copyOf(chunks);
    }
}
