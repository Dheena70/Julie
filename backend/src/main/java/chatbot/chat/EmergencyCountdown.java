package chatbot.chat;

import chatbot.EmergencyManager;
import chatbot.SecurityGuard;
import chatbot.chat.ConversationState.PendingEmergency;
import chatbot.chat.ConversationState.SessionState;
import chatbot.system.SystemActions;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class EmergencyCountdown {

    public static final int DELAY_SECONDS = 10;

    private static volatile boolean enabled = true;

    public static void setEnabled(boolean e) {
        enabled = e;
    }

    public static boolean isEnabled() {
        return enabled;
    }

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
        return scheduleAutoFire(state, delaySeconds, TimeUnit.SECONDS, null);
    }

    public static ScheduledFuture<?> scheduleAutoFire(SessionState state, long delaySeconds, SystemActions actions) {
        return scheduleAutoFire(state, delaySeconds, TimeUnit.SECONDS, actions);
    }

    public static ScheduledFuture<?> scheduleAutoFire(SessionState state, long delay, TimeUnit unit, SystemActions actions) {
        if (!enabled) {
            return null;
        }
        return SCHEDULER.schedule(() -> {
            try {
                PendingEmergency pe = state.pendingEmergency;
                if (pe != null && !pe.awaitingConfirmation) {
                    if (pe.resolved.compareAndSet(false, true)) {
                        state.pendingEmergency = null;
                        String broadcastResult = EmergencyManager.broadcastEmergency(null);
                        SecurityGuard.getInstance().logAudit("EMERGENCY AUTO-FIRE EXECUTED: " + (broadcastResult != null ? broadcastResult.replace('\n', ' ') : ""));
                        if (actions != null) {
                            if (broadcastResult != null && broadcastResult.contains("Alert failed for")) {
                                actions.speak("Alert failed, call 112 now, Boss.");
                            } else {
                                actions.speak("Alert attempted for emergency contacts, call 112 to verify, Boss.");
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                System.err.println("[EMERGENCY_SCHEDULER] Error during auto-fire emergency: " + t.getMessage());
                SecurityGuard.getInstance().logAudit("EMERGENCY AUTO-FIRE ERROR: " + t.getMessage());
                if (actions != null) {
                    actions.speak("Alert failed, call 112 now, Boss.");
                }
            }
        }, delay, unit);
    }

    public static void shutdown() {
        SCHEDULER.shutdownNow();
    }
}
