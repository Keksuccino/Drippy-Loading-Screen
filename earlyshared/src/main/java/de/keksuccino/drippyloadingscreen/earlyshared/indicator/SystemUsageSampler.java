package de.keksuccino.drippyloadingscreen.earlyshared.indicator;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Samples the CPU and memory usage of the game process for the usage indicators of the early window and its editor preview.<br>
 * Sampling runs on a background thread, because the first CPU load query can block for a noticeable time on some systems,
 * and the render thread must never stall. {@link #sample(long)} only ever returns the latest finished sample.
 */
public final class SystemUsageSampler implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final long DEFAULT_REFRESH_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(1L);
    private static final long WORKER_KEEP_ALIVE_SECONDS = 10L;

    /** Gets set once the JDK-specific OS bean turned out to be unavailable, so the failing lookup doesn't get repeated every second. */
    private static volatile boolean extendedOsBeanUnavailable;

    private final Supplier<UsageSnapshot> source;
    private final ExecutorService executor;
    private final long refreshIntervalNanos;
    private final AtomicBoolean refreshing = new AtomicBoolean();
    private volatile UsageSnapshot latest = UsageSnapshot.UNKNOWN;
    private boolean refreshRequested;
    private long lastRefreshRequestNanos;

    public SystemUsageSampler() {
        this(SystemUsageSampler::captureProcessUsage, createWorkerExecutor(), DEFAULT_REFRESH_INTERVAL_NANOS);
    }

    SystemUsageSampler(Supplier<UsageSnapshot> source, ExecutorService executor, long refreshIntervalNanos) {
        this.source = source;
        this.executor = executor;
        this.refreshIntervalNanos = Math.max(0L, refreshIntervalNanos);
    }

    /**
     * Returns the latest finished sample and schedules a background refresh when the last one is older than the refresh interval.<br>
     * Never blocks. Returns {@link UsageSnapshot#UNKNOWN} until the first sample is done.
     */
    public UsageSnapshot sample(long nowNanos) {
        boolean due = !this.refreshRequested || (nowNanos - this.lastRefreshRequestNanos) >= this.refreshIntervalNanos;
        if (due && this.refreshing.compareAndSet(false, true)) {
            this.refreshRequested = true;
            this.lastRefreshRequestNanos = nowNanos;
            try {
                this.executor.execute(this::refresh);
            } catch (RejectedExecutionException ex) {
                this.refreshing.set(false);
            }
        }
        return this.latest;
    }

    private void refresh() {
        try {
            UsageSnapshot snapshot = this.source.get();
            if (snapshot != null) {
                this.latest = snapshot;
            }
        } catch (Exception ex) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] Failed to sample the system usage for the early loading usage indicators", ex);
        } finally {
            this.refreshing.set(false);
        }
    }

    @Override
    public void close() {
        this.executor.shutdownNow();
    }

    static UsageSnapshot captureProcessUsage() {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long maxMemory = heap.getMax() > 0L ? heap.getMax() : Runtime.getRuntime().maxMemory();
        return new UsageSnapshot(readCpuLoad(), heap.getUsed(), maxMemory);
    }

    /**
     * Reads the CPU load of the game process, or the load of the whole system if the process load is unavailable.<br>
     * The JDK-specific OS bean lives in the {@code jdk.management} module, which is not guaranteed to be readable from the early window's
     * module layer, so linkage errors are expected here and mean the CPU load is unknown.
     */
    private static float readCpuLoad() {
        if (extendedOsBeanUnavailable) {
            return -1.0f;
        }
        try {
            OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean extendedBean) {
                double load = extendedBean.getProcessCpuLoad();
                if (load < 0.0D) {
                    load = extendedBean.getCpuLoad();
                }
                return load < 0.0D ? -1.0f : (float) Math.min(1.0D, load);
            }
        } catch (LinkageError error) {
            LOGGER.debug("[DRIPPY LOADING SCREEN] CPU load is unavailable for the early loading usage indicators", error);
        }
        extendedOsBeanUnavailable = true;
        return -1.0f;
    }

    private static ExecutorService createWorkerExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, WORKER_KEEP_ALIVE_SECONDS, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "Drippy-EarlyLoading-UsageSampler");
            thread.setDaemon(true);
            return thread;
        });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    /**
     * @param cpuLoad CPU load between 0 and 1, or a negative value if unknown.
     * @param usedMemoryBytes Used heap memory in bytes, or a negative value if unknown.
     * @param maxMemoryBytes Max heap memory in bytes, or a value of 0 or less if unknown.
     */
    public record UsageSnapshot(float cpuLoad, long usedMemoryBytes, long maxMemoryBytes) {

        public static final UsageSnapshot UNKNOWN = new UsageSnapshot(-1.0f, -1L, -1L);

        /** Returns the memory usage between 0 and 1, or a negative value if unknown. */
        public float memoryUsage() {
            if (this.usedMemoryBytes < 0L || this.maxMemoryBytes <= 0L) {
                return -1.0f;
            }
            return (float) Math.min(1.0D, (double) this.usedMemoryBytes / (double) this.maxMemoryBytes);
        }

    }

}
