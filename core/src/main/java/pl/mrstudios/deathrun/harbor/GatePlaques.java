package pl.mrstudios.deathrun.harbor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

/** Seven lacquered tablets. Load only beside actual visitors and never pin chunks. */
final class GatePlaques {
    private final TextDisplay[] current=new TextDisplay[GATES.length+1];
    private final World w;
    private int refreshTicks;

    GatePlaques(World w) { this.w=w; }

    void tick(boolean visible) {
        if (!visible) {
            if (refreshTicks!=0) remove();
            return;
        }
        if (refreshTicks++%10!=0) return;
        for (int i=0;i<current.length;i++) {
            var old=current[i];
            if (old!=null && old.isValid()) continue;
            var course=SkyCourse.of(w);
            var leg=course==null || i==0 ? null : course.path.get(i-1);
            int z=i==0 ? START : gate(i-1);
            if (course==null && !w.isChunkLoaded(0,(z-4)>>4)) continue;
            int lintel=(i==0 || i==6)?12:10;
            String word=course==null ? (i==0?"纸鸢港":GATES[i-1]):(i==0 ? course.title:course.names.get(i-1));
            var ink=Component.text(String.join(" ",word.split("")),
                    TextColor.color(i==6 ? 0xffdd77 : 0xffe7a8));
            Location location=new Location(w,.5,Y+lintel-.52,z-3.054,180,0);
            if (course!=null) {
                if(leg==null)location=new Location(w,.5,Y+10.48,START-.09,180,0);
                else location=new Location(w,leg.X(0,SkyPath.GATE)+.5-leg.dx()*.59,
                      Y+leg.Y(SkyPath.GATE)+10.48,leg.Z(0,SkyPath.GATE)+.5-leg.dz()*.59,leg.yaw()+180,0);
                if(!w.isChunkLoaded(location.getBlockX()>>4,location.getBlockZ()>>4))continue;
            }
            current[i]=w.spawn(location,TextDisplay.class,label -> {
                label.setPersistent(false);
                label.setInvulnerable(true);
                label.setGravity(false);
                label.setSilent(true);
                label.setBillboard(Display.Billboard.FIXED);
                label.setViewRange(1.15f);
                label.setDisplayHeight(2.5f);
                label.setDisplayWidth(6f);
                label.setAlignment(TextDisplay.TextAlignment.CENTER);
                label.setBackgroundColor(Color.fromARGB(0));
                label.setShadowed(true);
                label.setSeeThrough(false);
                label.setBrightness(new Display.Brightness(15,15));
                label.setTransformation(new Transformation(new Vector3f(),new AxisAngle4f(),new Vector3f(word.length()>3 ? 3.6f : 4.10f),new AxisAngle4f()));
                label.text(ink);
            });
        }
    }

    void remove() {
        for (int i=0;i<current.length;i++) {
            if (current[i]!=null && current[i].isValid()) current[i].remove();
            current[i]=null;
        }
        refreshTicks=0;
    }
}
