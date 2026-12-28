package pl.mrstudios.deathrun.harbor;

import java.io.IOException;
import java.time.Duration;

/** Main thread only. Paper can run other plugins' synchronous world creation
 * between scheduling a warm-up and the first tick that can submit a request. */
final class CoursePreload {
    private static final long TOTAL = Duration.ofMinutes(10).toNanos();
    private final long stall;
    private final int chunks;
    private long started, lastAdvance;
    private int finished = -1;

    CoursePreload(int chunks, Duration stall) {
        this.chunks = chunks;
        this.stall = stall.toNanos();
        if (chunks < 1 || this.stall <= 0 || this.stall >= TOTAL)
            throw new IllegalArgumentException("expected positive count and bounded timeout");
    }

    // Count only completed, verified futures. Repeated checks, submissions and
    // changes in queue length do not show that a chunk actually arrived.
    void tick(long now, int verified) throws IOException {
        if (verified < 0 || verified > chunks || verified < finished)
            throw new IOException("赛道区块进度无效");
        if (finished < 0) started = now;
        if (verified > finished) lastAdvance = now;
        finished = verified;
        if (now - started >= TOTAL)
            throw new IOException("赛道区块预载达到总时限，完成 " + finished + "/" + chunks);
        if (now - lastAdvance >= stall)
            throw new IOException("赛道区块预载停滞，完成 " + finished + "/" + chunks);
    }
}
