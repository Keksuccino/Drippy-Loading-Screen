package de.keksuccino.drippyloadingscreen.earlywindow.window.indicator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.keksuccino.drippyloadingscreen.earlywindow.window.indicator.SystemUsageSampler.UsageSnapshot;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class SystemUsageSamplerTest {

    private static final long INTERVAL = 1_000L;

    @Test
    void returnsUnknownUntilTheFirstSampleIsDone() {
        ManualExecutor executor = new ManualExecutor();
        SystemUsageSampler sampler = new SystemUsageSampler(() -> new UsageSnapshot(0.5f, 10L, 20L), executor, INTERVAL);

        assertSame(UsageSnapshot.UNKNOWN, sampler.sample(0L));
        assertEquals(1, executor.pending());

        executor.runAll();
        assertEquals(0.5f, sampler.sample(1L).cpuLoad());
    }

    @Test
    void refreshesOnlyAfterTheRefreshInterval() {
        AtomicInteger samples = new AtomicInteger();
        ManualExecutor executor = new ManualExecutor();
        SystemUsageSampler sampler = new SystemUsageSampler(countingSource(samples), executor, INTERVAL);

        sampler.sample(0L);
        executor.runAll();
        sampler.sample(INTERVAL - 1L);
        assertEquals(0, executor.pending(), "no refresh before the interval passed");

        sampler.sample(INTERVAL);
        assertEquals(1, executor.pending(), "refresh once the interval passed");
        executor.runAll();
        assertEquals(2, samples.get());
    }

    @Test
    void neverQueuesASecondRefreshWhileOneIsRunning() {
        ManualExecutor executor = new ManualExecutor();
        SystemUsageSampler sampler = new SystemUsageSampler(countingSource(new AtomicInteger()), executor, INTERVAL);

        sampler.sample(0L);
        sampler.sample(INTERVAL * 5L);
        sampler.sample(INTERVAL * 10L);
        assertEquals(1, executor.pending());
    }

    @Test
    void keepsTheLastSampleWhenSamplingFails() {
        ManualExecutor executor = new ManualExecutor();
        AtomicInteger calls = new AtomicInteger();
        UsageSnapshot first = new UsageSnapshot(0.25f, 1L, 2L);
        SystemUsageSampler sampler = new SystemUsageSampler(() -> {
            if (calls.getAndIncrement() == 0) {
                return first;
            }
            throw new IllegalStateException("sampling failed");
        }, executor, INTERVAL);

        sampler.sample(0L);
        executor.runAll();
        sampler.sample(INTERVAL);
        executor.runAll();
        assertSame(first, sampler.sample(INTERVAL + 1L));

        // A failed refresh must not block later refreshes
        sampler.sample(INTERVAL * 2L);
        assertEquals(1, executor.pending());
    }

    @Test
    void stopsSamplingAfterClose() {
        ManualExecutor executor = new ManualExecutor();
        SystemUsageSampler sampler = new SystemUsageSampler(countingSource(new AtomicInteger()), executor, INTERVAL);

        sampler.close();
        assertTrue(executor.isShutdown());
        assertSame(UsageSnapshot.UNKNOWN, sampler.sample(0L));
        assertEquals(0, executor.pending());
    }

    @Test
    void capturesRealProcessUsage() {
        UsageSnapshot snapshot = SystemUsageSampler.captureProcessUsage();
        assertTrue(snapshot.usedMemoryBytes() > 0L);
        assertTrue(snapshot.maxMemoryBytes() >= snapshot.usedMemoryBytes());
        assertTrue(snapshot.cpuLoad() <= 1.0f);
    }

    @Test
    void computesMemoryUsage() {
        assertEquals(0.25f, new UsageSnapshot(-1.0f, 256L, 1024L).memoryUsage(), 0.0001f);
        assertEquals(1.0f, new UsageSnapshot(-1.0f, 2048L, 1024L).memoryUsage(), 0.0001f);
        assertTrue(new UsageSnapshot(-1.0f, 256L, 0L).memoryUsage() < 0.0f, "unknown max memory");
        assertTrue(UsageSnapshot.UNKNOWN.memoryUsage() < 0.0f);
    }

    private static Supplier<UsageSnapshot> countingSource(AtomicInteger counter) {
        return () -> new UsageSnapshot(counter.incrementAndGet() / 100.0f, 1L, 2L);
    }

    /**
     * Executor that only runs tasks when told to, so tests control exactly when a background refresh finishes.
     */
    private static final class ManualExecutor extends AbstractExecutorService {

        private final Queue<Runnable> tasks = new ArrayDeque<>();
        private boolean shutdown;

        int pending() {
            return this.tasks.size();
        }

        void runAll() {
            Runnable task;
            while ((task = this.tasks.poll()) != null) {
                task.run();
            }
        }

        @Override
        public void execute(Runnable command) {
            if (this.shutdown) {
                throw new RejectedExecutionException("shut down");
            }
            this.tasks.add(command);
        }

        @Override
        public void shutdown() {
            this.shutdown = true;
        }

        @Override
        public List<Runnable> shutdownNow() {
            this.shutdown = true;
            List<Runnable> remaining = List.copyOf(this.tasks);
            this.tasks.clear();
            return remaining;
        }

        @Override
        public boolean isShutdown() {
            return this.shutdown;
        }

        @Override
        public boolean isTerminated() {
            return this.shutdown && this.tasks.isEmpty();
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return isTerminated();
        }

    }

}
