package pl.mrstudios.deathrun.harbor;

import java.util.*;

/** Fair rotation for short friend sessions. Ties are drawn anew each round. */
public final class OperatorRotation {
    private final Map<UUID,Long> last = new LinkedHashMap<>();
    private long turn;

    public Set<UUID> choose(Collection<UUID> group, int count, Random random) {
        var pool = new ArrayList<>(new LinkedHashSet<>(group));
        if (count < 0 || count > Math.max(0,pool.size()-1)) throw new IllegalArgumentException("reserve a runner");
        Collections.shuffle(pool, random);
        pool.sort(Comparator.comparingLong(id -> last.getOrDefault(id, 0L)));
        return Set.copyOf(pool.subList(0,count));
    }

    /** The waiting room can be cancelled. Only completed starts affect the next draw. */
    public void started(Collection<UUID> chosen) {
        // At seven players a draw of two can straddle the end of a rotation.
        // Preserve rank within the pair so the last unserved player stays first.
        var ordered = new ArrayList<>(new LinkedHashSet<>(chosen));
        ordered.sort(Comparator.comparingLong(id -> last.getOrDefault(id, 0L)));
        for (UUID id : ordered) {
            last.remove(id);
            last.put(id,++turn);
        }
        while (last.size()>128) last.remove(last.keySet().iterator().next());
    }
}

