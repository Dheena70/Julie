package chatbot.chat;

import chatbot.ContactBook;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

public class ConversationState {

    public static final long SESSION_IDLE_TTL_MS = 30 * 60 * 1000L; // 30 minutes
    public static final int MAX_SESSIONS = 1000;

    public static class PendingEmergency {
        public final long timestamp;
        public final boolean awaitingConfirmation;
        public final ScheduledFuture<?> autoFireFuture;
        public final AtomicBoolean resolved = new AtomicBoolean(false);

        public PendingEmergency(long timestamp, boolean awaitingConfirmation, ScheduledFuture<?> autoFireFuture) {
            this.timestamp = timestamp;
            this.awaitingConfirmation = awaitingConfirmation;
            this.autoFireFuture = autoFireFuture;
        }
    }

    public static class PendingWhatsApp {
        public final String targetPhone;
        public final String displayName;
        public final String text;
        public final long timestamp;
        public final boolean isBroadcast;
        public final List<String> broadcastTargets;

        public PendingWhatsApp(String targetPhone, String displayName, String text, long timestamp, boolean isBroadcast, List<String> broadcastTargets) {
            this.targetPhone = targetPhone;
            this.displayName = displayName;
            this.text = text;
            this.timestamp = timestamp;
            this.isBroadcast = isBroadcast;
            this.broadcastTargets = broadcastTargets != null ? broadcastTargets : List.of();
        }
    }

    public static class PendingAwaitingContent {
        public final String targetPhone;
        public final String displayName;
        public final long timestamp;
        public final boolean isBroadcast;
        public final List<String> broadcastTargets;

        public PendingAwaitingContent(String targetPhone, String displayName, long timestamp, boolean isBroadcast, List<String> broadcastTargets) {
            this.targetPhone = targetPhone;
            this.displayName = displayName;
            this.timestamp = timestamp;
            this.isBroadcast = isBroadcast;
            this.broadcastTargets = broadcastTargets != null ? broadcastTargets : List.of();
        }

        public PendingAwaitingContent(String targetPhone, String displayName, long timestamp) {
            this(targetPhone, displayName, timestamp, false, List.of());
        }
    }

    public static class PendingContactChoice {
        public final String originalQuery;
        public final List<ContactBook.ContactEntry> choices;
        public final String message;
        public final long timestamp;
        public int invalidAttempts = 0;

        public PendingContactChoice(String originalQuery, List<ContactBook.ContactEntry> choices, String message, long timestamp) {
            this.originalQuery = originalQuery;
            this.choices = choices;
            this.message = message;
            this.timestamp = timestamp;
        }

        public PendingContactChoice(String originalQuery, List<ContactBook.ContactEntry> choices, String message) {
            this(originalQuery, choices, message, System.currentTimeMillis());
        }
    }

    public static class SessionState {
        public volatile long lastAccessedTime = 0L;
        public volatile PendingEmergency pendingEmergency = null;
        public PendingWhatsApp pendingWhatsApp = null;
        public PendingAwaitingContent pendingAwaitingContent = null;
        public PendingContactChoice pendingContactChoice = null;
        public String pendingSlot = null;
        public long pendingCloseAllTimestamp = 0L;
        public String pendingNameCandidate = null;
        public boolean pendingForgetAllConfirmation = false;
        public String pendingPinAction = null;
        public long pendingPinTimestamp = 0L;
        public record PendingSaveContact(String name, String phone, long timestamp) {}
        public record PendingRemoveContact(String name, long timestamp) {}
        public PendingSaveContact pendingSaveContact = null;
        public PendingRemoveContact pendingRemoveContact = null;
        public String preferredLanguage = "en";

        public SessionState() {
            this.lastAccessedTime = System.currentTimeMillis();
        }

        public SessionState(long timestamp) {
            this.lastAccessedTime = timestamp;
        }

        public void clearNonEmergencyPending() {
            this.pendingWhatsApp = null;
            this.pendingAwaitingContent = null;
            this.pendingContactChoice = null;
            this.pendingSlot = null;
            this.pendingCloseAllTimestamp = 0L;
            this.pendingNameCandidate = null;
            this.pendingForgetAllConfirmation = false;
            this.pendingPinAction = null;
            this.pendingPinTimestamp = 0L;
            this.pendingSaveContact = null;
            this.pendingRemoveContact = null;
        }

        public boolean hasAnyPending(long now) {
            if (pendingWhatsApp != null && (now - pendingWhatsApp.timestamp <= 30000L)) return true;
            if (pendingAwaitingContent != null && (now - pendingAwaitingContent.timestamp <= 30000L)) return true;
            if (pendingContactChoice != null && (now - pendingContactChoice.timestamp <= 30000L)) return true;
            if (pendingSlot != null) return true;
            if (pendingCloseAllTimestamp > 0L && (now - pendingCloseAllTimestamp <= 10000L)) return true;
            if (pendingNameCandidate != null) return true;
            if (pendingForgetAllConfirmation) return true;
            if (pendingPinAction != null && (now - pendingPinTimestamp <= 30000L)) return true;
            if (pendingSaveContact != null && (now - pendingSaveContact.timestamp() <= 30000L)) return true;
            if (pendingRemoveContact != null && (now - pendingRemoveContact.timestamp() <= 30000L)) return true;
            return false;
        }

        public boolean hasAnyPending() {
            return hasAnyPending(System.currentTimeMillis());
        }
    }

    private final ConcurrentHashMap<String, SessionState> sessionStates = new ConcurrentHashMap<>();
    private final Clock clock;

    public ConversationState(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    public synchronized void cleanupExpiredSessions() {
        long now = clock.millis();
        for (Map.Entry<String, SessionState> entry : sessionStates.entrySet()) {
            String sid = entry.getKey();
            SessionState s = entry.getValue();
            if ("default".equals(sid)) continue;
            if (s.pendingEmergency != null) continue; // NEVER evict active emergency
            if (now - s.lastAccessedTime > SESSION_IDLE_TTL_MS) {
                sessionStates.remove(sid);
            }
        }

        if (sessionStates.size() > MAX_SESSIONS) {
            List<Map.Entry<String, SessionState>> candidates = new ArrayList<>();
            for (Map.Entry<String, SessionState> entry : sessionStates.entrySet()) {
                if ("default".equals(entry.getKey())) continue;
                if (entry.getValue().pendingEmergency != null) continue;
                candidates.add(entry);
            }
            candidates.sort(Comparator.comparingLong(e -> e.getValue().lastAccessedTime));
            int toRemove = sessionStates.size() - MAX_SESSIONS;
            for (int i = 0; i < toRemove && i < candidates.size(); i++) {
                sessionStates.remove(candidates.get(i).getKey());
            }
        }
    }

    public SessionState getSessionState(String sessionId) {
        cleanupExpiredSessions();
        String key = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : "default";
        SessionState s = sessionStates.computeIfAbsent(key, k -> new SessionState(clock.millis()));
        s.lastAccessedTime = clock.millis();
        return s;
    }

    public boolean hasSession(String sessionId) {
        String key = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : "default";
        return sessionStates.containsKey(key);
    }

    public int getActiveSessionCount() {
        return sessionStates.size();
    }

    public void clearAllSessions() {
        sessionStates.clear();
    }

    public ConcurrentHashMap<String, SessionState> getSessionStates() {
        return sessionStates;
    }
}
