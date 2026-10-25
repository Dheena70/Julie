package chatbot.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class TimerRegistry {

    private static final TimerRegistry INSTANCE = new TimerRegistry();

    private final ScheduledExecutorService scheduler;
    private final Map<String, ActiveTimer> activeTimers = new ConcurrentHashMap<>();
    private final AtomicLong counter = new AtomicLong(0);

    private static class ActiveTimer {
        final String id;
        final String label;
        final ScheduledFuture<?> future;

        ActiveTimer(String id, String label, ScheduledFuture<?> future) {
            this.id = id;
            this.label = label;
            this.future = future;
        }
    }

    private TimerRegistry() {
        this.scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "jarvis-timer-pool");
            t.setDaemon(true);
            return t;
        });
    }

    public static TimerRegistry getInstance() {
        return INSTANCE;
    }

    public synchronized String schedule(int seconds, String label, Runnable onComplete) {
        if (seconds < 1) {
            return null;
        }
        String id = "timer_" + counter.incrementAndGet() + "_" + UUID.randomUUID().toString().substring(0, 8);
        String cleanLabel = (label != null && !label.isBlank()) ? label : "Timer Alert";

        ScheduledFuture<?> future = scheduler.schedule(() -> {
            try {
                activeTimers.remove(id);
                if (onComplete != null) {
                    onComplete.run();
                }
            } catch (Throwable t) {
                System.err.println("[TimerRegistry] Error executing timer callback for " + id + ": " + t.getMessage());
            }
        }, seconds, TimeUnit.SECONDS);

        activeTimers.put(id, new ActiveTimer(id, cleanLabel, future));
        return id;
    }

    public synchronized boolean cancel(String timerId) {
        if (timerId == null) {
            return false;
        }
        ActiveTimer timer = activeTimers.remove(timerId);
        if (timer != null) {
            timer.future.cancel(false);
            return true;
        }
        return false;
    }

    public synchronized int cancelAll() {
        int count = activeTimers.size();
        for (ActiveTimer timer : activeTimers.values()) {
            timer.future.cancel(false);
        }
        activeTimers.clear();
        return count;
    }

    public synchronized boolean hasActiveTimer() {
        return !activeTimers.isEmpty();
    }

    public synchronized int getActiveTimerCount() {
        return activeTimers.size();
    }

    public synchronized void reset() {
        cancelAll();
        counter.set(0);
    }
}
