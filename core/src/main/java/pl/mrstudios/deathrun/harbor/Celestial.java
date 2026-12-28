package pl.mrstudios.deathrun.harbor;

import java.util.Random;
import static java.lang.Math.*;
import static pl.mrstudios.deathrun.harbor.SkyScene.*;

/** A conservatory gathered around a brass astrolabe. Fountain water is static inside this world. */
final class Celestial {
    private final SkyScene b;
    private final Random rng=new Random(9301521);
    private static final String[] PETALS={PETAL,GRAPE,"magenta_concrete",COOL,"orange_concrete","yellow_concrete",LAVENDER};
    Celestial(SkyScene b){ this.b=b; }
    void compose(){
        for(int j=0;j<30;j++){
            double a=2*PI*j/30;
            int x=41+r(cos(a)*(92+rng.nextInt(25))),z=44+r(sin(a)*(93+rng.nextInt(25)));
            int y=-32+rng.nextInt(34),rad=7+rng.nextInt(10);
            b.island(x,y,z,rad,23);
            if(j%3==1)tree(x,y,z,19+rng.nextInt(12),j%2==1);
            else if(j%3==2)flower(x,y,z,16+rng.nextInt(16),j);
            else gazebo(x,y,z,rad-2,15+rng.nextInt(16));
        }
        for(int j=0;j<28;j++){
            int x=-70+rng.nextInt(205),z=-58+rng.nextInt(214),y=-49+rng.nextInt(11);
            b.oval(x,y,z,28,2,12,CLOUD);b.oval(x+6,y,z+1,16,5,10,IVORY);
            b.oval(x-11,y+3,z,9,4,8,CLOUD);
        }
        for(int[] p:new int[][]{{-30,17,2,14},{-31,81,5,17},{28,122,-4,17},{83,128,1,20},{126,69,-1,16},{91,18,-7,19},
                {36,-23,-5,15},{42,71,-8,11},{-42,-31,-4,14}}) {
            int x=p[0],z=p[1],y=p[2],r=p[3];
            b.island(x,y,z,r+3,42);
            if(r>12)house(x,y,z,r);
            else fountain(x,y,z,10);
            for(int n=0;n<8;n++){
                int X=x+r(cos(n*PI*.25)*(r+1)),Z=z+r(sin(n*PI*.25)*(r+1));
                b.oval(X,y+1,Z,2,2,2,n%3==0?BLOOM:LEAF);
                if(n%2==0)b.pillar(X,-54,Z,y-2,WATER);
                if(n%3==1)flower(X,y,Z,9,n);
            }
        }
        arcade(-34,-1,27,0,37);
        arcade(45,4,123,1,23);
        arcade(124,1,3,0,21);
        arcade(-6,1,-51,1,28);
        for(int[] p:new int[][]{{24,6,0},{23,77,2},{-21,47,-2},{-18,114,3},{49,116,-1},{70,74,-4},
                {113,113,4},{114,39,2},{85,-22,-3},{24,38,-8},{-32,-22,0}}){
            int x=p[0],z=p[1],h=p[2];
            b.island(x,h,z,9,31);tree(x,h,z,15+rng.nextInt(8),rng.nextBoolean());
            for(int i=0;i<6;i++)flower(x+r(7*sin(i*PI/3)),h,z+r(7*cos(i*PI/3)),4+i%4,i);
        }
        for(int[] p:new int[][]{{22,56,19},{-24,100,26},{70,-5,27},{102,119,26},{25,-9,24},{127,28,28}}){
            int x=p[0],z=p[1],h=p[2];
            b.island(x,h,z,6,10);
            flower(x,h,z,10,x*x+z*z);
            b.pillar(x,-45,z,h-3,WATER);
            for(int s:BOTH)b.streamer(x,h+1,z,x+s*7,h-5,z+5,3);
        }
        b.island(50,0,19,22,44);
        fountain(50,0,19,19);
        armillary(50,34,19);
        for(int i=0;i<4;i++){
            double a=i*PI/2;
            int x=50+r(cos(a)*19),z=19+r(sin(a)*19);
            gazebo(x,0,z,4,11);
            b.pillar(x,-51,z,-4,WATER);
            b.pillar(x-1,-51,z,-4,WATER);
        }
        for(int[] v:new int[][]{{-25,34,59},{74,40,94},{10,43,104},{41,36,-13},{96,21,38}})butterfly(v[0],v[1],v[2]);
    }
    void arcade(int x,int y,int z,int dx,int ht){
        int dz=1-dx;
        for(int d=0;d<=48;d++){
            int X=x+d*dx,Z=z+d*dz,off=abs(d%16-8);
            int arch=ht-3-r(7-sqrt(max(0,49-off*off)));
            b.pillar(X,off>6?-38:arch,Z,ht,off%2==0?WHITE:IVORY);
            for(int s:BOTH){
                b.put(X+s*dz,arch,Z+s*dx,GOLD);
                b.put(X+s*dz,ht,Z+s*dx,TEAL);
                b.put(X+s*dz,ht+1,Z+s*dx,JADE);
                if(off==8)b.pillar(X+s*dz,-24,Z+s*dx,ht-6,MARBLE);
            }
            b.put(X,ht+1,Z,WATER);
            if(d%16==0){
                gazebo(X,ht+2,Z,3,8);
                for(int s:BOTH)b.pillar(X+s*dz*2,-54,Z+s*dx*2,ht-5,WATER);
            }
        }
    }
    void tree(int x,int y,int z,int height,boolean pink){
        b.box(x-1,y,z-1,x+1,y+height-3,z+1,DARK);
        String foliage=pink?CHERRY:BLOOM;
        for(int i=0;i<13;i++){
            double a=PI*2*i/13;
            int X=x+r(cos(a)*(5+i%4)),Z=z+r(sin(a)*(5+i%4));
            int h=y+height-4+i%5;
            b.line(x,y+height/2,z,X,h,Z,BARK);
            b.line(x,y+height/2,z,X+1,h,Z,DARK);
            b.oval(X,h+1,Z,4,3,4,i%4==0?LEAF:foliage);
            b.pillar(X,h-5,Z,h-1,LINK);b.put(X,h-6,Z,LIGHT);
            b.put(X,h-7,Z,GOLD);
            if(i%2==0)b.pillar(X+1,h-7,Z+1,h+1,foliage);
        }
        b.oval(x,y+height+3,z,7,5,7,foliage);
    }
    void flower(int x,int h,int z,int height,int kind){
        b.pillar(x,h,z,h+height,VINE);
        int radius=height<=8?2:height<=16?3:5;
        int y=h+height;
        for(int n=0;n<8;n++){
            double a=n*PI/4;
            int X=x+r(radius*cos(a)),Z=z+r(radius*sin(a));
            int edge=n%2==0?radius:radius-1;
            b.oval(X,y+n%2,Z,edge/2+1,1,edge/2+1,PETALS[(kind+n%2)%PETALS.length]);
            if(n%2==0)b.line(x,h+height/3,z,X,y-2,Z,LEAF);
        }
        b.oval(x,y+1,z,radius-1,2,radius-1,LIGHT);
        b.put(x,y+3,z,GOLD);
    }
    void gazebo(int x,int h,int z,int r,int height){
        b.disc(x,h,z,r,TEAL);
        for(int i=0;i<8;i++){
            int X=x+r((r-1)*cos(i*PI/4)),Z=z+r((r-1)*sin(i*PI/4));
            b.pillar(X,h+1,Z,h+height,WHITE);b.put(X,h+2,Z,GOLD);b.put(X,h+height-1,Z,LIGHT);
        }
        for(int i=0;i<=r;i++){
            int radius=r(sqrt(1-pow(i/(double)r,2))*r);
            b.disc(x,h+height+i,z,radius,(i&1)==0?JADE:TEAL);
            if(i==0)b.ring(x,h+height+i,z,r+1,1,GOLD);
        }
        b.beacon(x,h+height+r+1,z);
    }
    void house(int x,int h,int z,int r){
        int y=h+10;
        b.disc(x,h+1,z,r,WHITE);
        b.disc(x,h+2,z,r-1,MOSS);
        b.ring(x,h+2,z,r,1,GOLD);
        for(int i=1;i<=r;i++){
            int radius=r(sqrt(max(0,r*r-i*i)));
            b.ring(x,y+i,z,radius,1,i%5==0?JADE:SKY);
            if(i==r/2)b.ring(x,y+i,z,radius+1,1,GOLD);
        }
        for(int i=0;i<16;i++){
            double a=PI*i/8;
            int X=x+r(cos(a)*r),Z=z+r(sin(a)*r);
            b.pillar(X,h+3,Z,y,WHITE);b.put(X,y-2,Z,LIGHT);b.put(X,h+3,Z,GOLD);
            for(int k=0;k<=r*3;k++){
                double ang=PI*k/(6*r);
                int u=r(cos(ang)*r*cos(a)),d=r(cos(ang)*r*sin(a));
                b.put(x+u,y+r(sin(ang)*r),z+d,i%4==0?GOLD:TEAL);
            }
            if(i%3==1)flower(x+r(cos(a)*r*.6),h+2,z+r(sin(a)*r*.6),11,i);
            if(i%2==0)b.put(X,y+1,Z,PALE);
        }
        b.ring(x,y,z,r,2,JADE);b.ring(x,y,z,r+1,1,GOLD);
        b.ring(x,y-1,z,r,2,TEAL);
        b.pillar(x,h+3,z,y+r,LINK);b.oval(x,y+3,z,3,4,3,PALE);
        b.disc(x,y+r,z,4,TEAL);b.ring(x,y+r,z,4,1,GOLD);
        b.beacon(x,y+r+1,z);
    }
    void fountain(int x,int h,int z,int r){
        for(int i=0;i<4;i++){
            int v=r-i*(r/4);
            int y=h+i*3;
            b.disc(x,y,z,v,JADE);b.disc(x,y+1,z,v,WHITE);
            b.disc(x,y+2,z,v-1,WATER);b.ring(x,y+2,z,v,1,GOLD);
            b.ring(x,y+1,z,v-1,1,MINT);
            for(int k=0;k<8;k++){
                double a=k*PI/4;
                int X=x+r(cos(a)*v),Z=z+r(sin(a)*v);
                b.pillar(X,h-3,Z,y+2,TEAL);
                b.put(X,y+3,Z,LIGHT);
                if(i>0)b.pillar(X-r(cos(a)),y-1,Z-r(sin(a)),y+3,WATER);
            }
        }
        b.pillar(x,h+10,z,h+17,GOLD);
        b.oval(x,h+15,z,3,2,3,LIGHT);
    }
    void armillary(int x,int y,int z){
        b.oval(x,y,z,7,7,7,LIGHT);
        b.oval(x,y,z,6,6,6,GOLD);
        for(int k=0;k<4;k++){
            double pitch=new double[]{.14,.97,-.8,1.53}[k],angle=k*.91;
            int rad=15+k*3;
            for(int d=0;d<720;d++){
                double a=PI*d/360;
                double u=cos(a)*rad,v=sin(a)*rad*cos(pitch);
                int X=x+r(u*cos(angle)-v*sin(angle)),Z=z+r(u*sin(angle)+v*cos(angle));
                int H=y+r(sin(a)*rad*sin(pitch));
                if(k==3)b.oval(X,H,Z,1,1,1,JADE);
                else b.put(X,H-1,Z,TEAL);
                b.put(X,H,Z,d%10==0?LIGHT:GOLD);
                if(d%60==0)b.beacon(X,H+1,Z);
                if((d+127*k)%720==38)b.oval(X,H,Z,3,3,3,PETALS[k]);
            }
        }
        for(int k=0;k<16;k++){
            double a=PI*k/8;
            b.line(x+r(7*sin(a)),y+r(7*cos(a)),z,x+r(11*sin(a)),y+r(11*cos(a)),z,GOLD);
        }
    }
    void butterfly(int x,int h,int z){
        var color=PETALS[abs(x+z)%PETALS.length];
        for(int s:BOTH) {
            for(int u=1;u<=10;u++)for(int v=-5;v<=9;v++){
                double top=hypot((u-6)/4.8,(v-4)/5.4),base=hypot((u-4)/3.7,(v+2.4)/3.4);
                double t=min(top,base);if(t>1)continue;
                String m=t>.82?TWILIGHT:t>.62?GOLD:t<.25?PALE:color;
                b.put(x+s*u,h+v,z+u/3,m);
            }
            b.line(x,h+3,z,x+3*s,h+7,z,INK);b.put(x+3*s,h+7,z,LIGHT);
        }
        b.pillar(x,h-5,z,h+3,INK);
    }
}
