package pl.mrstudios.deathrun.classic.score;

import java.util.*;

/**
 * A race is settled once, at its natural end. Do not infer the winner from
 * a player's exit order or their current role (finishers are spectators).
 */
public final class RoundResults {
    private final Set<UUID> entrants = new LinkedHashSet<>();
    private final Set<UUID> deaths = new HashSet<>();
    private UUID first;

    public void start(Collection<UUID> runners, Collection<UUID> operators) {
        cancel();
        if (runners.isEmpty()) return;
        entrants.addAll(runners);
        entrants.addAll(operators);
        deaths.addAll(operators);
    }

    public void finish(UUID runner) {
        if (first == null && entrants.contains(runner) && !deaths.contains(runner)) first = runner;
    }

    public void cancel() {
        first = null;
        entrants.clear();
        deaths.clear();
    }

    public Map<UUID, Boolean> settle(Set<UUID> present) {
        var outcomes = new LinkedHashMap<UUID, Boolean>();
        for (UUID id : entrants)
            outcomes.put(id, first != null ? first.equals(id) : deaths.contains(id) && present.contains(id));
        cancel();
        return Map.copyOf(outcomes);
    }
}

