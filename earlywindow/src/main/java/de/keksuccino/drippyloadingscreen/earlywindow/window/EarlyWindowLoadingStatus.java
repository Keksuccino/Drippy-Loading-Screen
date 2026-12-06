package de.keksuccino.drippyloadingscreen.earlywindow.window;

import de.keksuccino.drippyloadingscreen.earlyshared.render.EarlyLoadingRenderer.LoggerMessage;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.EarlyLoadingLoggerHistory;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.EarlyLoadingStartupProfile;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.EarlyLoadingStartupTracker;
import de.keksuccino.drippyloadingscreen.earlyshared.startup.StartupStatus;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import org.jetbrains.annotations.Nullable;

/**
 * Collects what the mod loader reports about the game start (progress meters, task labels and log messages) for the progress bar and the logger
 * overlay of the early window. Labels can come from any thread, everything else has to get called on the thread that renders the early window.
 */
final class EarlyWindowLoadingStatus {

    /** How many lines the logger overlay can show. */
    private static final int LOGGER_LINES = 6;

    private final Path drippyConfigDirectory;
    private final EarlyLoadingStartupTracker tracker;
    private final ConcurrentLinkedQueue<String> pendingLabels = new ConcurrentLinkedQueue<>();
    private final EarlyLoadingLoggerHistory loggerHistory = new EarlyLoadingLoggerHistory(LOGGER_LINES);
    private final List<EarlyLoadingStartupTracker.Meter> meters = new ArrayList<>();
    private final List<LoggerMessage> loggerMessages = new ArrayList<>(LOGGER_LINES);

    EarlyWindowLoadingStatus(Path drippyConfigDirectory, long startNanos) {
        this.drippyConfigDirectory = drippyConfigDirectory;
        @Nullable EarlyLoadingStartupProfile profile = EarlyLoadingStartupProfile.load(drippyConfigDirectory);
        this.tracker = new EarlyLoadingStartupTracker(profile, startNanos);
    }

    /**
     * The mod loader reported a new task. Can get called from any thread.
     */
    void offerLabel(String label) {
        this.pendingLabels.add(label);
    }

    /**
     * Updates the status with the current progress meters of the mod loader.
     */
    StartupStatus update(long nowNanos) {
        String label;
        while ((label = this.pendingLabels.poll()) != null) {
            this.tracker.onPhase(label, nowNanos);
        }
        this.meters.clear();
        for (ProgressMeter meter : StartupNotificationManager.getCurrentProgress()) {
            this.meters.add(new EarlyLoadingStartupTracker.Meter(meter.name(), meter.current(), meter.steps()));
        }
        return this.tracker.update(this.meters, nowNanos);
    }

    /**
     * The latest messages of the mod loader for the logger overlay, the newest first.
     */
    List<LoggerMessage> loggerMessages(long nowNanos) {
        // The mod loader tells the age of the messages relative to when it got asked
        long askedNanos = System.nanoTime();
        List<StartupNotificationManager.AgeMessage> messages = StartupNotificationManager.getMessages();
        // The mod loader returns the newest message first
        for (int i = messages.size() - 1; i >= 0; i--) {
            StartupNotificationManager.AgeMessage message = messages.get(i);
            this.loggerHistory.offer(message.message(), message.message().getText(), askedNanos - message.age() * 1_000_000L);
        }
        this.loggerHistory.collect(nowNanos, this.loggerMessages);
        return this.loggerMessages;
    }

    boolean isComplete() {
        return this.tracker.isComplete();
    }

    /**
     * Marks the game start as done and saves how long it took, so the next game start can estimate its progress.
     */
    void complete(long nowNanos) {
        if (this.tracker.isComplete()) {
            return;
        }
        this.tracker.complete(nowNanos);
        EarlyLoadingStartupProfile profile = this.tracker.finishedProfile();
        if (profile != null) {
            profile.save(this.drippyConfigDirectory);
        }
    }

}
