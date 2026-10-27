package chatbot.chat;

import chatbot.EmergencyManager;
import chatbot.SecurityGuard;
import chatbot.chat.ConversationState.PendingEmergency;
import chatbot.chat.ConversationState.SessionState;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class EmergencyCountdown {

    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(1, r -> {
        Thread t = new Thread(r, "jarvis-emergency-scheduler");
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((th, ex) -> {
            System.err.println("[EMERGENCY_SCHEDULER] Uncaught exception in thread " + th.getName() + ": " + ex.getMessage());
            SecurityGuard.getInstance().logAudit("EMERGENCY SCHEDULER UNCAUGHT: " + ex.getMessage());
        });
        return t;
    });

    public static ScheduledFuture<?> scheduleAutoFire(SessionState state, long delaySeconds) {
        return SCHEDULER.schedule(() -> {
            try {
                PendingEmergency pe = state.pendingEmergency;
                if (pe != null && !pe.awaitingConfirmation) {
                    if (pe.resolved.compareAndSet(false, true)) {
                        state.pendingEmergency = null;
                        EmergencyManager.broadcastEmergency(null);
                    }
                }
            } catch (Throwable t) {
                System.err.println("[EMERGENCY_SCHEDULER] Error during auto-fire emergency: " + t.getMessage());
                SecurityGuard.getInstance().logAudit("EMERGENCY AUTO-FIRE ERROR: " + t.getMessage());
            }
        }, delaySeconds, TimeUnit.SECONDS);
    }

    public static void shutdown() {
        SCHEDULER.shutdownNow();
    }
}
