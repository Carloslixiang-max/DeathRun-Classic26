package pl.mrstudios.deathrun.harbor;

import java.util.Random;
import static java.lang.Math.*;
import static pl.mrstudios.deathrun.harbor.SkyScene.*;

/** Alpine cable railway, stepped limestone citadel and a working-size four-face clock. */
final class Snowline {
    private final SkyScene b;
    private final Random rng=new Random(41091618L);
    Snowline(SkyScene b){this.b=b;}
    void compose(){
        horizon();
        int[][] ridges={{-31,21,14},{-32,75,23},{22,46,21},{25,121,19},{78,81,23},
                {80,41,18},{120,-8,21},{68,-31,12},{-32,-44,10},{-53,108,16},{49,-62,15}};
        for(int[] p:ridges){
            int x=p[0],z=p[1],rad=p[2];
            b.island(x,-7,z,rad,37);
            for(int j=0;j<32;j++){
                double a=rng.nextDouble()*2*PI;
                int u=x+r(cos(a)*(rad-2)),d=z+r(sin(a)*(rad-2));
                if(j%3==0)pine(u,-6,d,10+rng.nextInt(10));
                else b.oval(u,-7,d,2,2,2,FROST);
            }
            if(rad<17){
                chalet(x,-5,z,6,10);
                if(rad>12)pinnacle(x+7,-5,z+6,3,19);
            }
        }
        hamlet(-32,75);hamlet(78,81);
        for(int i=-55;i<=143;i+=10){
            int x=-47+rng.nextInt(8);
            b.island(x,-13,i,8,27);pine(x,-12,i,rng.nextInt(13)+15);
        }
        for(int[] p:new int[][]{{24,42,33},{25,121,25},{114,-3,29},{-30,-11,22},{76,40,20}}){
            int x=p[0],z=p[1],top=p[2];
            b.island(x,-7,z,15,38);
            citadel(x,z,top);
        }
        for(int[] p:new int[][]{{-19,22,4},{21,-4,7},{24,78,7},{63,100,5},{60,20,4},{102,-16,9}}){
            int x=p[0],z=p[1],h=p[2];
            b.island(x,h-4,z,5,24);pine(x,h-3,z,18);
            pine(x+3,h-3,z+2,9);
        }
        for(int i=0;i<11;i++) {
            int x=-52+rng.nextInt(178),z=-46+rng.nextInt(174),h=-48+rng.nextInt(12);
            b.oval(x,h,z,28,3,10,CLOUD);b.oval(x+5,h,z-4,15,6,11,FROST);
        }
        dirigible(-30,49,49,1);dirigible(56,58,99,-1);dirigible(32,46,-25,-1);
    }
    void horizon(){
        for(int k=0;k<34;k++){
            double a=2*PI*k/34;
            int x=41+r(cos(a)*(104+rng.nextInt(21))),z=42+r(sin(a)*(102+rng.nextInt(27)));
            int base=19+rng.nextInt(13),height=36+rng.nextInt(56);
            for(int u=-base;u<=base;u++)for(int d=-base;d<=base;d++){
                double theta=atan2(u,d);
                double factor=1-hypot(u,d)/(base*(.82+.10*sin(4*theta)+.08*cos(11*theta)));
                if(factor<0)continue;
                int h= -40+r(pow(factor,1.38)*(height+32))+pattern(u,2,d)%5;
                int cap=h>20?min(h+22,7+pattern(u,k,d)%12):2;
                String rock=(u-d)%4==1?GRAY:(u+d)%7==2?"andesite":BASE;
                b.pillar(x+u,-56,z+d,h-cap,rock);
                b.pillar(x+u,h-cap+1,z+d,h,h>12?FROST:(u-d)%5==0?ICE:IVORY);
            }
        }
    }
    void pine(int x,int h,int z,int n){
        b.pillar(x,h,z,h+n-1,BARK);
        for(int i=3;i<n;i++){
            int w=max(1,r((n-i)*.31)-(i%3));
            for(int u=-w;u<=w;u++)for(int d=-w;d<=w;d++){
                if(abs(u)+abs(d)>w+1 || u==0 && d==0)continue;
                b.put(x+u,h+i,z+d,PINE);
                if((i%3==0 || abs(u)+abs(d)==w+1) && pattern(u,i,d)%3<2)
                    b.put(x+u,h+i+1,z+d,FROST);
            }
        }
        b.put(x,h+n,z,FROST);
    }
    void chalet(int x,int y,int z,int radius,int ht){
        int r=radius;
        for(int u=-r;u<=r;u++)for(int d=-r;d<=r;d++){
            int a=abs(u),e=abs(d);
            if(a!=r && e!=r)continue;
            int dist=a==r?e:a;
            for(int i=0;i<ht;i++){
                boolean frame=dist==r || dist==0 || i%5==0;
                boolean lit=dist>=2 && dist<=3 && i%5>=2;
                b.put(x+u,y+i,z+d,frame?DARK:lit ? (i%5==4?HONEY:LIGHT):(i<4?GRAY:ROSE));
            }
        }
        for(int u=-r-1;u<=r+1;u++){
            int top=y+ht+r+1-abs(u);
            b.box(x+u,top-1,z-r-2,x+u,top,z+r+2,SLATE);
            b.box(x+u,top+1,z-r-2,x+u,top+1,z+r+2,FROST);
            if(abs(u)<=r)for(int s:BOTH)b.pillar(x+u,y+ht,z+s*r,top-1,u%3==0?BARK:IVORY);
        }
        b.box(x-4,y+ht,z-2,x-3,y+ht+r+2,z-1,"bricks");
        for(int i=0;i<3;i++)b.oval(x-4-i*2,y+ht+r+5+i*4,z-1,1+i,1,1,CLOUD);
    }
    void pinnacle(int x,int y,int z,int size,int height){
        int h=y+height;
        for(int u=-size;u<=size;u++)for(int d=-size;d<=size;d++){
            if(abs(u)!=size && abs(d)!=size)continue;
            int v=min(abs(u),abs(d));
            for(int k=y;k<=h;k++){
                boolean arch=v==0 || v==1 && (k-y)%8!=6;
                boolean lit=arch && (k-y)%8>=2 && (k-y)%8<=6;
                b.put(x+u,k,z+d,k==h?GOLD:(k-y)%8==0?SLATE:v==size?SILVER:lit?LIGHT:WHITE);
            }
        }
        for(int i=0;i<=size*3+4;i++){
            int w=size+1-i/3;
            for(int u=-w;u<=w;u++)for(int d=-w;d<=w;d++){
                if(max(abs(u),abs(d))!=w)continue;
                String mat=i%3==0?FROST:abs(u)==abs(d)?SLATE:BLUE;
                b.put(x+u,h+1+i,z+d,mat);
            }
        }
        b.beacon(x,h+size*3+6,z);
        for(int i=1;i<6;i++)b.pillar(x+i,h+size*3+7-i/4,z,h+size*3+8+(i%3>0?1:0),i==2?GOLD:RUBY);
    }
    void hamlet(int x,int z){
        for(int s:BOTH){
            chalet(x+9*s,-6,z-8,6,10);
            chalet(x+10*s,-6,z+7,5,7);
        }
        pinnacle(x,-5,z,4,29);pine(x,-6,z+15,21);
        b.streamer(x-16,9,z,x+16,9,z,4);
    }
    void citadel(int x,int z,int top){
        int h=top+2;
        boolean dial=(x==24 || x==114);
        String crown=x==76?JADE:x==25?SLATE:INDIGO;
        b.box(x-10,-9,z-10,x+10,-2,z+10,GRAY);
        for(int q=0;q<4;q++){
            int ux=q==0?1:q==1?-1:0,uz=q==2?1:q==3?-1:0;
            for(int a=-8;a<=8;a++){
                int X=x+ux*8+a*uz,Z=z+uz*8+a*ux;
                for(int k=-4;k<=h+9;k++){
                    int v=abs(a);
                    int row=Math.floorMod(k+4,12);
                    boolean glass=(v<=1||v>=4&&v<=5) && row>=3 && row<=9;
                    String wall=v==8||v==3?GRAY:row<=1?SLATE:row==2?GOLD:glass?(v%2==0?LIGHT:AMBER):IVORY;
                    b.put(X,k,Z,wall);
                }
                for(int k=-7;k<=7;k++){
                    double radius=hypot(a,k);
                    if(!dial){
                        int u=abs(a),v=abs(k);
                        if(u+v<=7) {
                            String inlay=u+v==7?GOLD:u==0||v==0?LIGHT:u==v?SKY:u+v<=4?TEAL:SLATE;
                            b.put(x+ux*9+a*uz,h+k,z+uz*9+a*ux,inlay);
                        }
                        continue;
                    }
                    if(radius>7.45)continue;
                    int j=radius>6.65?9:10;
                    b.put(x+ux*j+a*uz,h+k,z+uz*j+a*ux,radius>=6.65?GOLD:radius>5.5?INK:LIGHT);
                }
            }
            if(!dial)continue;
            for(int i=0;i<12;i++){
                double a=PI*i/6;
                int n=r(5*sin(a)),v=r(5*cos(a));
                b.put(x+11*ux+n*uz,h+v,z+11*uz+n*ux,i%3==0?RUBY:INK);
            }
            for(int s:BOTH)for(int n=0;n<5;n++){
                int v=s<0?n/2:n;
                b.put(x+ux*11+n*uz*s,h+v,z+uz*11+n*ux*s,SLATE);
            }
            b.put(x+ux*12,h,z+uz*12,GOLD);
        }
        for(int s:BOTH)for(int t:BOTH){
            pinnacle(x+9*s,-5,z+9*t,3,dial ? top+6:top-1);
            for(int level=6;level<top-5;level+=8) {
                b.box(x+9*s-4,level,z+9*t-4,x+9*s+4,level,z+9*t+4,SLATE);
                b.box(x+9*s-4,level+1,z+9*t-4,x+9*s+4,level+1,z+9*t+4,FROST);
                for(int i=-2;i<=2;i++){
                    b.put(x+9*s+i,level+2,z+13*t,i%2==0?GRAY:GOLD);
                    b.put(x+13*s,level+2,z+9*t+i,i%2==0?GRAY:GOLD);
                }
            }
            b.pillar(x+11*s,-8,z+11*t,top-3,SLATE);
        }
        for(int y=0;y<=22;y++){
            int radius=10-y/2;
            b.disc(x,h+10+y,z,radius,y%5==0?FROST:y%2==1?SLATE:crown);
            b.ring(x,h+10+y,z,radius,1,y%6==0?GOLD:y%2==0?FROST:crown);
        }
        b.pillar(x,h+31,z,h+36,GOLD);
        b.oval(x,h+38,z,2,2,2,LIGHT);
        b.beacon(x,h+41,z);
    }
    // Draw the service wires after carving the route. Cabins hang well above the runner envelope.
    void tram(){
        cable(-30,-11,-32,75,44,39);
        cable(24,42,76,40,53,48);
        cable(-32,75,25,121,39,50);
        cable(76,40,114,-3,47,52);
        cable(25,121,78,81,50,39);
    }
    void cable(int x,int z,int X,int Z,int lo,int hi){
        int n=max(abs(X-x),abs(Z-z));
        for(int i=0;i<=n;i++){
            double f=i/(double)n;
            int u=x+r(f*(X-x)),d=z+r(f*(Z-z)),h=r(lo+(hi-lo)*f-7*sin(PI*f));
            b.put(u,h,d,INK);b.put(u,h+1,d,GRAY);
            if(i>0) {
                double prev=(i-1)/(double)n;
                int up=r(lo+(hi-lo)*prev-7*sin(PI*prev));
                int U=x+r(prev*(X-x)),D=z+r(prev*(Z-z));
                if(u!=U && d!=D)b.put(u,h,D,INK);
                if(h!=up)b.put(U,h,D,GRAY);
            }
            if(i%9==4)b.put(u,h-1,d,LIGHT);
            if(i==n/2){
                b.pillar(u,h-4,d,h,LINK);
                b.box(u-3,h-9,d-2,u+3,h-7,d+2,RUBY);
                b.box(u-3,h-6,d-2,u+3,h-5,d+2,HONEY);
                for(int k:new int[]{-3,0,3})for(int s:BOTH)b.pillar(u+k,h-7,d+s*2,h-4,RUBY);
                b.box(u-3,h-4,d-2,u+3,h-4,d+2,GRAY);
                b.box(u-3,h-3,d-2,u+3,h-3,d+2,FROST);
                b.box(u-2,h-6,d-1,u+2,h-6,d+1,LIGHT);
            }
        }
    }
    void dirigible(int x,int h,int z,int dir){
        for(int d=-11;d<=11;d++){
            int rad=r(sqrt(1-pow(d/11.5,2))*5.2);
            for(int u=-rad;u<=rad;u++)for(int k=-rad;k<=rad;k++){
                if(hypot(u,k)>rad+.45)continue;
                b.put(x+u,h+k,z+d,d%5==0?GOLD:k>=2?CLOUD:k==0?IVORY:k<=-2?DARK:RUBY);
            }
        }
        b.box(x-2,h-10,z-5,x+2,h-9,z+5,TREE);
        b.box(x-2,h-8,z-5,x+2,h-8,z+5,LIGHT);
        b.box(x-2,h-7,z-6,x+2,h-7,z+6,SLATE);
        for(int s:BOTH)for(int t:BOTH)b.pillar(x+2*s,h-9,z+t*4,h-4,RAIL);
        b.box(x,h,z-12*dir,x,h+7,z-12*dir,RUBY);
        b.line(x-6,h,z-11*dir,x+6,h,z-11*dir,GOLD);
    }
}
