package pl.mrstudios.deathrun.classic.vote;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** Main-thread LRU of course IDs. Selections never mutate the order. Only an opened start gate does. */
public final class CourseHistory {
    private static final int CAP=128;
    private static final Pattern ID=Pattern.compile("[a-z0-9_-]{1,64}");
    private final List<String> recent=new ArrayList<>();
    private final Path file;
    private final Logger log;
    private boolean writable=true;

    public CourseHistory(Path home,Logger log){
        this.file=home.resolve("started-courses.txt");this.log=log;
        try {
            if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return;
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>9000)
                throw new IOException("unrecognized history");
            var data=Files.readAllLines(file);
            if(data.size()>CAP || new HashSet<>(data).size()!=data.size()
                    || data.stream().anyMatch(id-> !ID.matcher(id).matches()))throw new IOException("bad course record");
            recent.addAll(data);
        }catch(IOException ex){warn();}
    }
    private void warn() {
        writable=false;
        log.warning("保留现有地图轮换记录，本次仅在内存更新。请在停服时检查 started-courses.txt。");
    }
    public String choose(Map<String,Integer> eligible) {
        return eligible.keySet().stream().min(Comparator
                .comparingInt((String id)->eligible.get(id)).reversed()
                .thenComparingInt(recent::indexOf).thenComparing(Comparator.naturalOrder()))
                .orElseThrow(()->new IllegalArgumentException("No eligible courses"));
    }
    public void started(String id) {
        if (id==null || !ID.matcher(id).matches() || (!recent.isEmpty() && recent.getLast().equals(id)))return;
        recent.remove(id); recent.add(id);
        if(recent.size()>CAP)recent.removeFirst();
        if(!writable)return;
        Path temp=null;
        try {
            if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))
                throw new IOException("not a file");
            temp=Files.createTempFile(file.getParent(),".course-",".tmp");
            Files.write(temp,recent,StandardOpenOption.TRUNCATE_EXISTING);
            Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } catch(IOException e){
            warn();
            if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}
        }
    }
}
