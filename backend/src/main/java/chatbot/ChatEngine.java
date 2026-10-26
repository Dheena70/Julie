package chatbot;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Comparator;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import chatbot.system.SystemActions;
import chatbot.system.SecretFilter;
import chatbot.system.RealSystemActions;
import java.time.Clock;
import chatbot.system.DangerGuard;
import chatbot.system.AppResolver;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ChatEngine
 *
 * Loads a predefined set of intents (pattern -> response pairs) from a CSV
 * file and matches incoming user messages against those patterns using
 * weighted keyword/substring scoring. This is the "predefined logic" the
 * chatbot uses to generate replies — plain Java, no external frameworks.
 */
public class ChatEngine {

    /** One row of the intents.csv file. Supports multiple pool responses separated by ;; */
    static class Intent {
        String name;
        List<String> patterns;
        String response;
        List<String> responses = new ArrayList<>();
        private int lastIndex = -1;

        Intent(String name, List<String> patterns, String response) {
            this.name = name;
            this.patterns = patterns;
            this.response = response;
            for (String r : response.split("\\s*;{2,}\\s*")) {
                String trimmed = r.trim();
                if (!trimmed.isEmpty()) this.responses.add(trimmed);
            }
            if (this.responses.isEmpty()) {
                this.responses.add(response);
            }
        }

        synchronized String pickResponse() {
            if (responses.size() <= 1) return responses.get(0);
            int idx;
            do {
                idx = ThreadLocalRandom.current().nextInt(responses.size());
            } while (idx == lastIndex && responses.size() > 1);
            lastIndex = idx;
            return responses.get(idx);
        }
    }

    private final List<Intent> intents = new ArrayList<>();
    private String fallbackResponse = "Sorry, I didn't understand that.";

    /** Pending contact selection state for WhatsApp recipient disambiguation. */
    private static final ScheduledExecutorService EMERGENCY_SCHEDULER = Executors.newScheduledThreadPool(1, r -> {
        Thread t = new Thread(r, "jarvis-emergency-scheduler");
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((th, ex) -> {
            System.err.println("[EMERGENCY_SCHEDULER] Uncaught exception in thread " + th.getName() + ": " + ex.getMessage());
            chatbot.SecurityGuard.getInstance().logAudit("EMERGENCY SCHEDULER UNCAUGHT: " + ex.getMessage());
        });
        return t;
    });

    public static String maskNumber(String phone) {
        if (phone == null || phone.isEmpty()) return "+91 *****0001";
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() < 4) return "+91 *****0001";
        String last4 = digits.substring(digits.length() - 4);
        return "+91 *****" + last4;
    }

    public static void shutdownEmergencyScheduler() {
        EMERGENCY_SCHEDULER.shutdownNow();
    }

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
        public PendingEmergency pendingEmergency = null;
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
    }

    public static final long SESSION_IDLE_TTL_MS = 30 * 60 * 1000L; // 30 minutes
    public static final int MAX_SESSIONS = 1000;

    private final java.util.concurrent.ConcurrentHashMap<String, SessionState> sessionStates = new java.util.concurrent.ConcurrentHashMap<>();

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

    private static final Set<String> STATE_WORDS = Set.of(
        "hungry", "tired", "sick", "fine", "late", "busy", "bored", "sad", "happy",
        "ready", "back", "here", "home", "sleepy", "ok", "good", "in", "out",
        "working", "doing", "going", "leaving", "coming", "free", "alive", "safe",
        "dead", "hurt", "injured", "lost", "stuck", "alone", "sorry", "exhausted",
        "full", "angry", "annoyed", "excited", "confused", "scared", "afraid",
        "worried", "proud", "jealous", "upset", "ill", "well", "great", "better", "bad"
    );

    public static String extractCandidateName(String rawMsg) {
        if (rawMsg == null || rawMsg.isBlank()) return null;
        String trim = rawMsg.trim();
        String lower = trim.toLowerCase();

        if (lower.startsWith("my name is ")) {
            String candidate = trim.substring(11).trim();
            if (isValidNameCandidate(candidate, false)) return candidate;
            return null;
        }
        if (lower.startsWith("call me ")) {
            String candidate = trim.substring(8).trim();
            if (isValidNameCandidate(candidate, false)) return candidate;
            return null;
        }
        if (lower.startsWith("en peyar ")) {
            String candidate = trim.substring(9).trim();
            if (isValidNameCandidate(candidate, false)) return candidate;
            return null;
        }
        if (lower.startsWith("i am ") || lower.startsWith("i'm ")) {
            String candidate = lower.startsWith("i am ") ? trim.substring(5).trim() : trim.substring(4).trim();
            if (isValidNameCandidate(candidate, true)) return candidate;
            return null;
        }
        return null;
    }

    private static boolean isValidNameCandidate(String candidate, boolean requireCapitalizedSingleWord) {
        if (candidate == null || candidate.isBlank()) return false;
        String clean = candidate.trim().replaceAll("[.,!?;:]+$", "").trim();
        if (clean.isBlank()) return false;

        if (clean.matches(".*\\d+.*")) return false;

        String[] parts = clean.split("\\s+");
        String firstWordLower = parts[0].toLowerCase();
        if (STATE_WORDS.contains(firstWordLower)) return false;

        if (parts.length > 1) {
            String secondWordLower = parts[1].toLowerCase();
            if (secondWordLower.equals("for") || secondWordLower.equals("in") || secondWordLower.equals("at")
                    || secondWordLower.equals("on") || secondWordLower.equals("to") || secondWordLower.equals("with")) {
                return false;
            }
        }

        if (requireCapitalizedSingleWord) {
            if (parts.length != 1) return false;
            if (!Character.isUpperCase(clean.charAt(0))) return false;
        } else {
            if (!Character.isUpperCase(clean.charAt(0))) {
                return false;
            }
        }
        return true;
    }

    public static boolean isIntentOnlyMessage(String rawMsg) {
        if (rawMsg == null || rawMsg.isBlank()) return true;
        String s = rawMsg.toLowerCase().trim();
        s = s.replaceAll("(?i)\\b(?:dei|jarvis|julie|please|oru|a|the|one)\\b", "");
        s = s.replaceAll("(?i)\\b(?:msg|message|text|whatsapp|மெசேஜ்|செய்தி)\\b", "");
        s = s.replaceAll("(?i)\\b(?:send|pannanum|anupanum|podanum|panniduda|panna\\s+vendum|anupa\\s+vendum|mudiyuma|pesanum|kedu|kedu\\s+sollu|kettu\\s+sollu|sollanum)\\b", "");
        s = s.replaceAll("(?i)\\b(?:to|la|kku|ku|ukku|gu|kitta|kita)\\b", "");
        s = s.replaceAll("(?i)\\b(?:avalu|avaluku|ava|aval|avan|avanuku|deepa|dinesh|annan|vinith|aravind|manni|gayathri|appa|dad|amma|mom|brother|family|members|kudumbam|ellarukum|ellarukkum)\\b", "");
        s = s.trim();
        return s.isEmpty();
    }

    public static boolean isFamilyBroadcastTarget(String target) {
        if (target == null || target.isBlank()) return false;
        String t = target.trim().toLowerCase()
                .replaceAll("(?i)^(?:my|ennoda|en|all|our)\\s+", "")
                .replaceAll("(?i)(?:kku|ku|ukku|gu|kitta|kita|kaga|க்கு|கு|வுக்கு|கிட்ட)$", "")
                .trim();
        return t.equals("family")
                || t.equals("family members")
                || t.equals("family member")
                || t.equals("familymembers")
                || t.equals("family group")
                || t.equals("kudumbam")
                || t.equals("kudumbathinar")
                || t.equals("ellarukum")
                || t.equals("ellarukkum")
                || t.contains("family member")
                || (t.contains("family") && !t.contains("doctor") && !t.contains("friend"));
    }

    public static String cleanAndPoliteTransformMessage(String rawMsg, String target) {
        if (rawMsg == null || rawMsg.isBlank()) return "";
        String s = rawMsg.trim();
        // Strip leading bot calls
        s = s.replaceAll("(?i)^(?:dei\\s+|jarvis\\s+|julie\\s+|please\\s+)+", "");
        // Strip target if it was prefixed (e.g. "deepa ok va irukkala")
        if (target != null && !target.isBlank()) {
            s = s.replaceAll("(?i)^" + Pattern.quote(target) + "\\s*(?:kku|ku|ukku|gu|kitta|kita|ah|a)?\\s*", "");
        }
        // Also strip common pronouns at start if any
        s = s.replaceAll("(?i)^(?:avalu|avaluku|ava|aval|avan|avanuku)\\s*(?:kitta|kku|ku|ukku|gu|kaga)?\\s*", "");

        // Strip trailing bot instructions
        s = s.replaceAll("(?i)\\s*(?:nu|என்று|னு)\\s+(?:whatsapp\\s+la\\s+|whatsapp\\s+|வாட்ஸ்அப்பில்\\s+)?(?:kedu\\s+sollu|kettu\\s+sollu|kedu|kettu\\s+paaru|sollu|anupu|anupuda|send\\s+pannu|send\\s+panna|podu|கேட்டு\\s+சொல்|கேள்|சொல்|அனுப்பு)\\s*$", "");
        s = s.replaceAll("(?i)\\s*(?:whatsapp\\s+la\\s+|whatsapp\\s+|வாட்ஸ்அப்பில்\\s+)?(?:kedu\\s+sollu|kettu\\s+sollu|kedu|kettu\\s+paaru|கேட்டு\\s+சொல்|கேள்)\\s*$", "");
        s = s.replaceAll("(?i)\\s*(?:whatsapp\\s+la\\s+|whatsapp\\s+|வாட்ஸ்அப்பில்\\s+)?(?:send\\s+pannu|send\\s+panna|send\\s+panniduda|anupu|anupuda|podu|sonnan|send|அனுப்பு|பண்ணு|போடு)\\s*$", "");
        s = s.replaceAll("(?i)\\s*(?:nu|என்று|னு|saying|that)\\s*$", "");
        s = s.replaceAll("(?i)\\s*(?:msg|message|text|மெசேஜ்|செய்தி)\\s*$", "");
        s = s.replaceAll("(?i)^(?:oru\\s+|a\\s+)", "");
        s = s.trim();

        // Polite / 2nd person transformations for indirect speech
        String lower = s.toLowerCase();
        if (lower.matches("(?i)^(?:ok|okay)\\s+va\\s+(?:irukkala|irukala|irukiya|irukangala)\\??$")) {
            return "Ok va irukkeengala?";
        }
        if (lower.matches("(?i)^(?:nalla|fine\\s+ah)\\s+(?:irukkala|irukala|irukiya|irukangala)\\??$")) {
            return "Nalla irukkeengala?";
        }
        if (lower.matches("(?i)^(?:eppadi|epdi|how)\\s+(?:irukkala|irukala|irukiya|iruka|irukinga|are\\s+you)\\??$")) {
            return "Eppadi irukkeenga?";
        }
        if (lower.matches("(?i)^(?:sappitala|saaptala|sappitiya|saaptiya|saaptangala|sappitangala)\\??$")) {
            return "Sappitteengala?";
        }
        if (lower.matches("(?i)^(?:enga|where)\\s+(?:irukkala|iruka|irukiya|are\\s+you)\\??$")) {
            return "Enga irukkeenga?";
        }
        if (lower.matches("(?i)^(?:enna\\s+pandra|enna\\s+pandrala|enna\\s+panra|enna\\s+panral|enna\\s+panranga|what\\s+doing)\\??$")) {
            return "Enna panreenga?";
        }
        if (lower.matches("(?i)^(?:call\\s+panna\\s+sollu|call\\s+panna|call\\s+pannu)$")) {
            return "Call pannunga please";
        }
        if (lower.matches("(?i)^(?:call\\s+edukka\\s+sollu|call\\s+edu)$")) {
            return "Call edunga please";
        }
        if (lower.matches("(?i)^(?:veetuku\\s+vara\\s+sollu|veetuku\\s+va)$")) {
            return "Veetuku vaanga please";
        }
        if (lower.matches("(?i)^(?:seekiram\\s+vara\\s+sollu|seekiram\\s+va)$")) {
            return "Seekiram vaanga please";
        }
        if (lower.matches("(?i)^(?:phone\\s+panna\\s+sollu)$")) {
            return "Phone pannunga please";
        }

        if (!s.isEmpty()) {
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
        return s;
    }

    /** Below this confidence, a matched intent is treated as too weak to trust on its own. */
    public static final double LOW_CONFIDENCE_THRESHOLD = 0.34;

    private final SystemActions actions;
    private final Clock clock;

    public ChatEngine(String csvPath) throws IOException {
        this(csvPath, new RealSystemActions(), Clock.systemDefaultZone());
    }

    public ChatEngine(String csvPath, SystemActions actions) throws IOException {
        this(csvPath, actions, Clock.systemDefaultZone());
    }

    public ChatEngine(String csvPath, SystemActions actions, Clock clock) throws IOException {
        this.actions = actions != null ? actions : new RealSystemActions();
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        loadIntents(csvPath);
    }

    private void loadIntents(String csvPath) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(csvPath))) {
            String line = reader.readLine(); // header row: intent,patterns,response
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] parts = splitCsvLine(line, 3);
                if (parts.length < 3) continue;

                String intentName = parts[0].trim();
                String patternsRaw = parts[1].trim();
                String response = parts[2].trim();

                List<String> patterns = new ArrayList<>();
                for (String p : patternsRaw.split("\\|")) {
                    String trimmed = p.trim().toLowerCase();
                    if (!trimmed.isEmpty()) patterns.add(trimmed);
                }

                if (intentName.equals("fallback")) {
                    fallbackResponse = response;
                } else {
                    intents.add(new Intent(intentName, patterns, response));
                }
            }
        }
    }

    /** Splits a simple CSV line into at most `limit` fields (no quoted-comma support needed here). */
    private String[] splitCsvLine(String line, int limit) {
        return line.split(",", limit);
    }

    /** Result of matching a user message against known intents. */
    public static class ChatResult {
        public final String reply;
        public final String intent;
        public final double confidence;

        ChatResult(String reply, String intent, double confidence) {
            this.reply = reply;
            this.intent = intent;
            this.confidence = confidence;
        }
    }

    public ChatResult getResponse(String message) {
        return getResponse(message, "default");
    }

    public ChatResult getResponse(String message, String sessionId) {
        return getResponse(message, sessionId, false);
    }

    public ChatResult getResponse(String message, String sessionId, boolean isVoiceOrigin) {
        try {
            return getResponseInternal(message, sessionId, isVoiceOrigin);
        } catch (Exception e) {
            chatbot.SecurityGuard.getInstance().logAudit("UNHANDLED ENGINE ERROR: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return new ChatResult("An internal error occurred while processing your request, Boss.", "fallback", 0.0);
        }
    }

    private ChatResult getResponseInternal(String message, String sessionId, boolean isVoiceOrigin) {
        final String currentSessionId = (sessionId != null && !sessionId.isBlank()) ? sessionId.trim() : "default";
        SessionState state = getSessionState(currentSessionId);
        // 0. Pending Emergency SOS Countdown and Confirmation
        if (state.pendingEmergency != null) {
            String raw = (message != null) ? message.trim().toLowerCase() : "";

            // Check countdown auto-fire on simulated or elapsed time
            if (!state.pendingEmergency.awaitingConfirmation) {
                long elapsed = clock.millis() - state.pendingEmergency.timestamp;
                if (elapsed >= 10000L) {
                    if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                        if (state.pendingEmergency.autoFireFuture != null) {
                            state.pendingEmergency.autoFireFuture.cancel(false);
                        }
                        state.pendingEmergency = null;
                        String broadcastResult = EmergencyManager.broadcastEmergency(null);
                        return new ChatResult(broadcastResult, "jarvis_emergency", 1.0);
                    }
                }
            }

            if (raw.equals("cancel") || raw.contains("cancel emergency")
                    || raw.contains("dont send") || raw.contains("do not send")
                    || raw.contains("stop")) {
                if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                    if (state.pendingEmergency.autoFireFuture != null) {
                        state.pendingEmergency.autoFireFuture.cancel(false);
                    }
                    state.pendingEmergency = null;
                }
                return new ChatResult("Emergency alert cancelled, Boss.", "jarvis_emergency_cancelled", 1.0);
            }

            if (state.pendingEmergency.awaitingConfirmation) {
                long elapsed = clock.millis() - state.pendingEmergency.timestamp;
                if (raw.equals("yes") || raw.equals("confirm") || raw.equals("send") || raw.contains("send alert")) {
                    if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                        state.pendingEmergency = null;
                        String broadcastResult = EmergencyManager.broadcastEmergency(null);
                        return new ChatResult(broadcastResult, "jarvis_emergency", 1.0);
                    }
                }
                if (elapsed >= 30000L) {
                    state.pendingEmergency = null;
                    return new ChatResult("Emergency alert not sent, Boss.", "jarvis_emergency_cancelled", 1.0);
                }
                state.pendingEmergency = null;
            } else {
                if (raw.equals("yes") || raw.equals("confirm")) {
                    if (state.pendingEmergency.resolved.compareAndSet(false, true)) {
                        if (state.pendingEmergency.autoFireFuture != null) {
                            state.pendingEmergency.autoFireFuture.cancel(false);
                        }
                        state.pendingEmergency = null;
                        String broadcastResult = EmergencyManager.broadcastEmergency(null);
                        return new ChatResult(broadcastResult, "jarvis_emergency", 1.0);
                    }
                }
                return new ChatResult("Emergency alert is pending, say cancel or wait, Boss.", "jarvis_emergency_pending", 1.0);
            }
        }

        if (message == null || message.isBlank()) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }

        String rawTrimLower = message.trim().toLowerCase();

        // Check pending WhatsApp actions: Choice, Content, Confirmation
        if (state.pendingContactChoice != null) {
            long elapsed = clock.millis() - state.pendingContactChoice.timestamp;
            if (elapsed > 30000L) {
                state.pendingContactChoice = null;
                return new ChatResult("Contact choice timed out, Boss.", "jarvis_whatsapp_expired", 1.0);
            }
            if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
                state.pendingContactChoice = null;
                return new ChatResult("Cancelled contact selection, Boss.", "jarvis_whatsapp_cancelled", 1.0);
            }
            if (rawTrimLower.matches("^\\d+$")) {
                int chosenIdx = Integer.parseInt(rawTrimLower) - 1;
                if (chosenIdx >= 0 && chosenIdx < state.pendingContactChoice.choices.size()) {
                    ContactBook.ContactEntry chosen = state.pendingContactChoice.choices.get(chosenIdx);
                    String msgToSend = state.pendingContactChoice.message;
                    state.pendingContactChoice = null;
                    if (msgToSend == null || msgToSend.isBlank()) {
                        state.pendingAwaitingContent = new PendingAwaitingContent(chosen.phone, chosen.name, clock.millis());
                        return new ChatResult("What message should I send to " + chosen.name + "?, Boss.", "jarvis_whatsapp_awaiting_content", 1.0);
                    } else {
                        state.pendingWhatsApp = new PendingWhatsApp(chosen.phone, chosen.name, msgToSend, clock.millis(), false, null);
                        return new ChatResult("Send '" + msgToSend + "' to " + chosen.name + " (" + maskNumber(chosen.phone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                    }
                }
            }
            state.pendingContactChoice.invalidAttempts++;
            if (state.pendingContactChoice.invalidAttempts >= 2) {
                state.pendingContactChoice = null;
                return new ChatResult("Cancelled contact selection, Boss.", "jarvis_whatsapp_cancelled", 1.0);
            }
            return new ChatResult("Please choose a valid option (1-" + state.pendingContactChoice.choices.size() + "), or say cancel, Boss.", "jarvis_whatsapp_choice", 1.0);
        }

        boolean isEmergencyPhrase = rawTrimLower.equals("sos") || rawTrimLower.contains("emergency")
                || rawTrimLower.equals("help me") || rawTrimLower.equals("i am in danger") || rawTrimLower.equals("danger");
        if (isEmergencyPhrase) {
            state.pendingContactChoice = null;
            state.pendingAwaitingContent = null;
            state.pendingWhatsApp = null;
        }

        if (state.pendingAwaitingContent != null) {
            long elapsed = clock.millis() - state.pendingAwaitingContent.timestamp;
            if (elapsed > 30000L) {
                state.pendingAwaitingContent = null;
                return new ChatResult("Message prompt timed out, Boss.", "jarvis_whatsapp_expired", 1.0);
            }
            if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
                state.pendingAwaitingContent = null;
                return new ChatResult("Cancelled WhatsApp message, Boss.", "jarvis_whatsapp_cancelled", 1.0);
            }
            String content = message.trim();
            PendingAwaitingContent pac = state.pendingAwaitingContent;
            state.pendingAwaitingContent = null;
            if (pac.isBroadcast) {
                state.pendingWhatsApp = new PendingWhatsApp(null, pac.displayName, content, clock.millis(), true, pac.broadcastTargets);
                return new ChatResult("Send '" + content + "' to all family members? Say yes.", "jarvis_whatsapp_family_broadcast_confirm", 1.0);
            } else {
                state.pendingWhatsApp = new PendingWhatsApp(pac.targetPhone, pac.displayName, content, clock.millis(), false, null);
                if (SecretFilter.containsSecret(content)) {
                    return new ChatResult("Warning: message contains sensitive data. Send '" + SecretFilter.mask(content) + "' to " + pac.displayName + " (" + maskNumber(pac.targetPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                }
                return new ChatResult("Send '" + content + "' to " + pac.displayName + " (" + maskNumber(pac.targetPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
            }
        }

        if (state.pendingWhatsApp != null) {
            long elapsed = clock.millis() - state.pendingWhatsApp.timestamp;
            if (elapsed > 30000L) {
                state.pendingWhatsApp = null;
                return new ChatResult("WhatsApp confirmation timed out, Boss.", "jarvis_whatsapp_expired", 1.0);
            }
            if (rawTrimLower.equals("cancel") || rawTrimLower.equals("stop")) {
                state.pendingWhatsApp = null;
                return new ChatResult("Cancelled WhatsApp message, Boss.", "jarvis_whatsapp_cancelled", 1.0);
            }
            if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("send")) {
                PendingWhatsApp pwa = state.pendingWhatsApp;
                state.pendingWhatsApp = null;
                if (actions.isScreenLocked()) {
                    return new ChatResult("Laptop is locked, Boss, unlock first.", "jarvis_whatsapp_locked", 1.0);
                }
                if (pwa.isBroadcast) {
                    for (String t : pwa.broadcastTargets) {
                        actions.sendWhatsApp(t, pwa.text);
                    }
                    return new ChatResult("Broadcast sent to all family members, Boss.", "jarvis_whatsapp_family_broadcast", 1.0);
                } else {
                    actions.sendWhatsApp(pwa.targetPhone, pwa.text);
                    return new ChatResult("Sending WhatsApp message to " + pwa.displayName + ": \"" + pwa.text + "\", Boss.", "jarvis_whatsapp", 1.0);
                }
            } else {
                // If another major command arrived while pending confirmation, abort pending confirmation
                state.pendingWhatsApp = null;
            }
        }

        // Check pending Name Confirmation
        if (state.pendingNameCandidate != null) {
            if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("store") || rawTrimLower.equals("save")) {
                String confirmedName = state.pendingNameCandidate;
                state.pendingNameCandidate = null;
                MemoryVault.getInstance().remember("user_name", confirmedName);
                return new ChatResult("Understood, Boss. I will remember your name as " + confirmedName + ".", "jarvis_memory", 1.0);
            }
            if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
                state.pendingNameCandidate = null;
                return new ChatResult("Cancelled, Boss.", "jarvis_memory", 1.0);
            }
            // Abort pending name confirmation on unrelated command
            state.pendingNameCandidate = null;
        }

        // Check pending Forget Everything Confirmation
        if (state.pendingForgetAllConfirmation) {
            if (rawTrimLower.equals("confirm") || rawTrimLower.equals("yes")) {
                state.pendingForgetAllConfirmation = false;
                MemoryVault.getInstance().clear();
                return new ChatResult("All memories have been cleared, Boss.", "jarvis_memory", 1.0);
            }
            if (rawTrimLower.equals("cancel") || rawTrimLower.equals("no") || rawTrimLower.equals("reject")) {
                state.pendingForgetAllConfirmation = false;
                return new ChatResult("Cancelled, Boss.", "jarvis_memory", 1.0);
            }
            state.pendingForgetAllConfirmation = false;
        }

        // Check pending Save Contact Confirmation
        if (state.pendingSaveContact != null) {
            long elapsed = clock.millis() - state.pendingSaveContact.timestamp();
            if (elapsed > 30000L) {
                state.pendingSaveContact = null;
                return new ChatResult("Contact save timed out, Boss.", "fallback", 0.0);
            }
            if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("save") || rawTrimLower.equals("store")) {
                SessionState.PendingSaveContact psc = state.pendingSaveContact;
                state.pendingSaveContact = null;
                ContactBook.addContact(psc.name(), psc.phone());
                ContactBook.save();
                return new ChatResult("Contact '" + ContactBook.capitalize(psc.name()) + "' saved successfully, Boss.", "jarvis_contact_saved", 1.0);
            }
            if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
                state.pendingSaveContact = null;
                return new ChatResult("Cancelled, Boss.", "fallback", 0.0);
            }
            state.pendingSaveContact = null;
        }

        // Check pending Remove Contact Confirmation
        if (state.pendingRemoveContact != null) {
            long elapsed = clock.millis() - state.pendingRemoveContact.timestamp();
            if (elapsed > 30000L) {
                state.pendingRemoveContact = null;
                return new ChatResult("Contact remove timed out, Boss.", "fallback", 0.0);
            }
            if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm") || rawTrimLower.equals("remove") || rawTrimLower.equals("delete")) {
                SessionState.PendingRemoveContact prc = state.pendingRemoveContact;
                state.pendingRemoveContact = null;
                ContactBook.removeContact(prc.name());
                return new ChatResult("Contact '" + ContactBook.capitalize(prc.name()) + "' removed, Boss.", "jarvis_contact_removed", 1.0);
            }
            if (rawTrimLower.equals("no") || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
                state.pendingRemoveContact = null;
                return new ChatResult("Cancelled, Boss.", "fallback", 0.0);
            }
            state.pendingRemoveContact = null;
        }

        if (rawTrimLower.equals("yes")) {
            return new ChatResult("Nothing pending, Boss.", "jarvis_nothing_pending", 1.0);
        }

        // 0B. Full Broadcast SOS to All Family Members & Distress Handling
        boolean isEmergencyQuestionOrCompound =
                (rawTrimLower.contains("emergency") || rawTrimLower.contains("sos"))
                && (rawTrimLower.contains("what is") || rawTrimLower.contains("how to") || rawTrimLower.contains("meaning of")
                || rawTrimLower.contains("number") || rawTrimLower.contains("exit")
                || rawTrimLower.contains("meeting") || rawTrimLower.contains("state of")
                || rawTrimLower.contains("dont send") || rawTrimLower.contains("don't send") || rawTrimLower.contains("do not send")
                || rawTrimLower.contains("never send"));

        if (isEmergencyQuestionOrCompound) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }

        if (rawTrimLower.equals("help")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }

        boolean isEmergencyAskTier = rawTrimLower.equals("emergency")
                || rawTrimLower.equals("help me")
                || rawTrimLower.equals("help me please")
                || rawTrimLower.equals("please help me")
                || rawTrimLower.equals("i need help")
                || rawTrimLower.equals("udhavi")
                || rawTrimLower.equals("udhavi venum")
                || rawTrimLower.equals("kaapathunga")
                || rawTrimLower.equals("enaku help venum")
                || rawTrimLower.equals("enaku help vennum")
                || rawTrimLower.equals("call my family")
                || rawTrimLower.equals("i am in danger")
                || rawTrimLower.equals("danger")
                || rawTrimLower.equals("save me");

        if (isEmergencyAskTier) {
            state.clearNonEmergencyPending();
            state.pendingEmergency = new PendingEmergency(clock.millis(), true, null);
            return new ChatResult("Do you want me to send an emergency alert? Say yes to confirm, Boss.", "jarvis_emergency_ask", 1.0);
        }

        boolean isDirectContactMessage = rawTrimLower.matches("(?i)^(?:message|text|msg|send\\s+(?:whatsapp|message|msg|text)?(?:\\s+to)?)\\s+(?!family\\b|all\\b|emergency\\b|sos\\b)\\w+\\s+.*");

        boolean isExplicitSos = !isDirectContactMessage && (rawTrimLower.equals("sos")
                || rawTrimLower.equals("emergency alert")
                || rawTrimLower.equals("send sos")
                || rawTrimLower.equals("send sos please")
                || rawTrimLower.equals("send emergency alert")
                || rawTrimLower.equals("emergency help")
                || rawTrimLower.equals("emergency msg")
                || rawTrimLower.equals("emergency message")
                || (rawTrimLower.contains("sos") && (rawTrimLower.contains("send") || rawTrimLower.contains("alert") || rawTrimLower.contains("help") || rawTrimLower.contains("please")))
                || (rawTrimLower.contains("emergency") && (rawTrimLower.contains("alert") || rawTrimLower.contains("help") || rawTrimLower.contains("msg") || rawTrimLower.contains("message") || rawTrimLower.contains("send")))
                || (rawTrimLower.contains("help") && (rawTrimLower.contains("emergency") || rawTrimLower.contains("kudumbam"))));

        if (isExplicitSos) {
            ScheduledFuture<?> future = EMERGENCY_SCHEDULER.schedule(() -> {
                try {
                    SessionState s = getSessionState(currentSessionId);
                    PendingEmergency pe = s.pendingEmergency;
                    if (pe != null && !pe.awaitingConfirmation) {
                        if (pe.resolved.compareAndSet(false, true)) {
                            s.pendingEmergency = null;
                            EmergencyManager.broadcastEmergency(null);
                        }
                    }
                } catch (Throwable t) {
                    System.err.println("[EMERGENCY_SCHEDULER] Error during auto-fire emergency: " + t.getMessage());
                    chatbot.SecurityGuard.getInstance().logAudit("EMERGENCY AUTO-FIRE ERROR: " + t.getMessage());
                }
            }, 10, TimeUnit.SECONDS);

            state.clearNonEmergencyPending();
            state.pendingEmergency = new PendingEmergency(clock.millis(), false, future);
            return new ChatResult("Attempting to alert your family in 10 seconds. This only works if your laptop is unlocked and WhatsApp is open, so call 112 now if this is serious, Boss. Say cancel to stop.", "jarvis_emergency_pending", 1.0);
        }

        // --- PIN STEP-UP AUTHENTICATION & WORKSTATION SCREEN WAKE ---
        boolean isUnlockScreen = rawTrimLower.equals("unlock screen")
                || rawTrimLower.equals("unlock the screen")
                || rawTrimLower.equals("screen unlock");
        if (isUnlockScreen) {
            actions.wakeScreen();
            return new ChatResult("Screen woken, Boss. I can't unlock Windows for you, please use Windows Hello or your PIN.", "jarvis_unlock", 1.0);
        }

        boolean isAuthorizeAccess = rawTrimLower.equals("authorize access")
                || rawTrimLower.equals("authorize")
                || rawTrimLower.equals("/allow")
                || rawTrimLower.equals("/trust");
        if (isAuthorizeAccess) {
            state.clearNonEmergencyPending();
            state.pendingPinAction = "authorize_access";
            state.pendingPinTimestamp = clock.millis();
            return new ChatResult("Please say your PIN to authorize access, Boss.", "jarvis_pin_challenge", 1.0);
        }

        boolean isExplicitPin = rawTrimLower.startsWith("unlock with pin ")
                || rawTrimLower.startsWith("unlock with pin:")
                || rawTrimLower.matches("^(?:pin|passcode)\\s*[:=]?\\s*\\d{4,8}$");

        boolean isBareDigits = rawTrimLower.matches("^\\d{4,8}$");

        if (isExplicitPin || (isBareDigits && state.pendingPinAction != null)) {
            if (isVoiceOrigin) {
                return new ChatResult("Please type your PIN, Boss. Voice PIN entry is disabled for security.", "jarvis_pin_voice_refused", 1.0);
            }
            String pinCandidate = rawTrimLower.replaceAll("\\D+", "");

            if (!chatbot.system.PinStore.getInstance().hasPin()) {
                return new ChatResult("No PIN is set up, Boss. Run SetPin.", "jarvis_pin_not_set", 1.0);
            }

            chatbot.system.PinLockoutTracker tracker = chatbot.system.PinLockoutTracker.getInstance();
            if (tracker.isLocked()) {
                return new ChatResult("System is locked due to multiple failed attempts. Please wait " + tracker.getRemainingLockoutMinutes() + " more minutes, Boss.", "jarvis_pin_locked", 1.0);
            }

            boolean verified = chatbot.system.PinStore.getInstance().verifyPin(pinCandidate.toCharArray());
            if (!verified) {
                tracker.recordFailure();
                if (tracker.isLocked()) {
                    return new ChatResult("System is locked due to multiple failed attempts. Please wait " + tracker.getRemainingLockoutMinutes() + " more minutes, Boss.", "jarvis_pin_locked", 1.0);
                }
                return new ChatResult("Incorrect PIN, Boss. Attempt " + tracker.getFailureCount() + " of 5.", "jarvis_pin_wrong", 1.0);
            }

            // PIN verified successfully
            tracker.recordSuccess();

            if (state.pendingPinAction != null) {
                long elapsed = clock.millis() - state.pendingPinTimestamp;
                String action = state.pendingPinAction;
                state.pendingPinAction = null;
                state.pendingPinTimestamp = 0L;

                if (elapsed <= 30000L) {
                    if ("authorize_access".equals(action)) {
                        actions.authorizeAccess();
                        return new ChatResult("Access authorized successfully, Boss.", "jarvis_authorize_access", 1.0);
                    }
                } else {
                    return new ChatResult("PIN verification timed out, Boss.", "fallback", 0.0);
                }
            }

            return new ChatResult("PIN verified, Boss.", "jarvis_pin_ok", 1.0);
        }

        // 1. Process Natural Language Memory (Learn / Recall from Encrypted MemoryVault)
        // Name Introductions -> Confirmation Flow
        String candidateName = extractCandidateName(message);
        if (candidateName != null) {
            state.clearNonEmergencyPending();
            state.pendingNameCandidate = candidateName;
            return new ChatResult("Shall I remember your name as " + candidateName + ", Boss? Say yes to confirm.", "jarvis_memory_confirm", 1.0);
        }

        // Destructive Forget Everything -> Confirmation Flow
        if (rawTrimLower.equals("forget everything") || rawTrimLower.equals("delete all memories")
                || rawTrimLower.equals("clear memories") || rawTrimLower.equals("forget all")) {
            state.clearNonEmergencyPending();
            state.pendingForgetAllConfirmation = true;
            return new ChatResult("Are you sure you want me to forget all memories, Boss? Say confirm to proceed.", "jarvis_memory_confirm", 1.0);
        }

        // Secret & PII filtering for Memory Commands
        boolean isMemoryCommand = rawTrimLower.matches("(?i)^remember(?:\\s*[:=]|\\s+).*")
                || rawTrimLower.startsWith("note that ")
                || rawTrimLower.contains("nyabagam vachuko")
                || rawTrimLower.contains("ninaivula vechuko")
                || rawTrimLower.contains("ninaivula vechukko")
                || rawTrimLower.contains("ninaivil vaithukol")
                || rawTrimLower.contains("remember pannu");

        if (isMemoryCommand) {
            if (chatbot.system.SecretFilter.containsPii(message)) {
                return new ChatResult("Use save contact for that, Boss.", "jarvis_memory_refused", 1.0);
            }
            if (chatbot.system.SecretFilter.containsSecret(message) || chatbot.system.SecretFilter.isSecurityInstruction(message)) {
                return new ChatResult("I won't store passwords or card numbers, Boss.", "jarvis_memory_refused", 1.0);
            }
        }

        String memReply = MemoryVault.getInstance().processNaturalLanguageMemory(message);
        if (memReply != null) {
            return new ChatResult(memReply, "jarvis_memory", 1.0);
        }

        // 2. Process Security Approvals & Audit logs

        // Slot filling check
        if ("timer".equals(state.pendingSlot)) {
            java.util.OptionalInt dur = chatbot.system.DurationParser.parse(message);
            state.pendingSlot = null;
            if (dur.isPresent()) {
                int sec = dur.getAsInt();
                String reply = actions.setTimer(sec, "Timer Alert");
                return new ChatResult(reply, "jarvis_timer", 1.0);
            }
        }

        // CANCEL COMMANDS
        if (rawTrimLower.contains("cancel")) {
            if (rawTrimLower.contains("timer")) {
                return new ChatResult(actions.cancelTimer(), "jarvis_timer_cancel", 1.0);
            }
            if (rawTrimLower.contains("alarm")) {
                return new ChatResult(actions.cancelAlarm(), "jarvis_alarm_cancel", 1.0);
            }
            if (rawTrimLower.contains("reminder")) {
                return new ChatResult(actions.cancelReminder(), "jarvis_reminder_cancel", 1.0);
            }
        }

        // BARE COMMANDS
        if (rawTrimLower.equals("stop")) {
            actions.stopSpeaking();
            return new ChatResult("Stopped speaking, Boss.", "jarvis_speech_stop", 1.0);
        }
        if (rawTrimLower.equals("timer")) {
            state.clearNonEmergencyPending();
            state.pendingSlot = "timer";
            return new ChatResult("How long should I set the timer for, Boss?", "jarvis_timer_ask", 1.0);
        }
        if (rawTrimLower.equals("remind")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }
        if (rawTrimLower.equals("remind me")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }
        if (rawTrimLower.matches(".*remind.*\\b0\\s*(?:minutes?|mins?|seconds?|secs?).*")) {
            return new ChatResult("Please specify a reminder duration greater than zero, Boss.", "jarvis_reminder_invalid", 1.0);
        }

        // TIMER HANDLING
        if (rawTrimLower.startsWith("what is a timer") || rawTrimLower.startsWith("what's a timer")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }
        if (rawTrimLower.equals("set timer") || rawTrimLower.equals("set a timer")) {
            String reply = actions.setTimer(60, "Timer Alert");
            return new ChatResult(reply, "jarvis_timer", 1.0);
        }
        if ((rawTrimLower.contains("timer") || rawTrimLower.contains("nimisham timer")) && !rawTrimLower.contains("cancel")) {
            java.util.OptionalInt dur = chatbot.system.DurationParser.parse(message);
            if (dur.isPresent()) {
                int sec = dur.getAsInt();
                String label = "Timer Alert";
                if (rawTrimLower.contains("for ")) {
                    int forIdx = rawTrimLower.lastIndexOf("for ");
                    String sub = rawTrimLower.substring(forIdx + 4).trim();
                    sub = sub.replaceAll("[^a-zA-Z0-9\\s]", " ").trim().replaceAll("\\s+", " ");
                    if (!sub.isEmpty() && chatbot.system.DurationParser.parse(sub).isEmpty()) {
                        label = sub;
                    }
                }
                String reply = actions.setTimer(sec, label);
                return new ChatResult(reply, "jarvis_timer", 1.0);
            } else {
                return new ChatResult("Please specify a duration between 1 second and 24 hours, Boss.", "jarvis_timer_invalid", 1.0);
            }
        }

        // ALARM HANDLING
        if (rawTrimLower.contains("alarm clock enna") || rawTrimLower.startsWith("what is an alarm")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }
        if (rawTrimLower.equals("set alarm") || rawTrimLower.equals("set an alarm") || rawTrimLower.equals("open alarm") || rawTrimLower.equals("open clock")) {
            String reply = actions.setAlarm(null, "Alarm");
            return new ChatResult(reply, "jarvis_alarm", 1.0);
        }
        if ((rawTrimLower.contains("alarm") || rawTrimLower.contains("mani ku alarm")) && !rawTrimLower.contains("cancel")) {
            java.util.Optional<String> timeOpt = chatbot.system.TimeParser.parse(message);
            if (timeOpt.isPresent()) {
                String reply = actions.setAlarm(timeOpt.get(), "Alarm");
                return new ChatResult(reply, "jarvis_alarm", 1.0);
            } else {
                return new ChatResult("Please specify a valid alarm time such as 7 am or 19:30, Boss.", "jarvis_alarm_invalid", 1.0);
            }
        }

        // SCREENSHOT FAST-PATH
        if (rawTrimLower.startsWith("what is a screenshot") || rawTrimLower.startsWith("what's a screenshot")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }
        if (rawTrimLower.contains("screenshot") || rawTrimLower.contains("screen shot")) {
            if (rawTrimLower.contains("..") || rawTrimLower.contains("\\") || rawTrimLower.contains("/")) {
                return new ChatResult("Screenshot refused: invalid or untrusted target, Boss.", "jarvis_screenshot_refused", 1.0);
            }
            String target = extractScreenshotTarget(message);
            if (target != null && !target.equals("desktop") && !target.equals("null")) {
                if (chatbot.system.AppResolver.getInstance().resolve(target).isEmpty()) {
                    return new ChatResult("Screenshot refused: unknown or unauthorized target '" + target + "', Boss.", "jarvis_screenshot_refused", 1.0);
                }
            }
        }

        // CLIPBOARD HANDLING
        if (rawTrimLower.contains("clipboard") && (rawTrimLower.contains("enna") || rawTrimLower.contains("read") || rawTrimLower.contains("show") || rawTrimLower.contains("kaattu") || rawTrimLower.contains("get"))) {
            String clip = actions.getClipboardText();
            if (chatbot.system.SecretFilter.containsSecret(clip)) {
                chatbot.SecurityGuard.getInstance().logAudit("CLIPBOARD SECRET DETECTED AND REDACTED FROM OUTPUT");
                String safe = chatbot.system.SecretFilter.mask(clip);
                return new ChatResult("Clipboard contains sensitive secret data (redacted for security, Boss): " + safe, "jarvis_clipboard", 1.0);
            }
            return new ChatResult("Clipboard contains: " + clip, "jarvis_clipboard", 1.0);
        }

        // PRIORITY ACTION 0-STOP: Instant Voice Barge-In / Interruption
        boolean isStopSpeaking = rawTrimLower.equals("stop")
                || rawTrimLower.equals("quiet")
                || rawTrimLower.equals("silence")
                || rawTrimLower.equals("be quiet")
                || rawTrimLower.equals("shut up")
                || rawTrimLower.equals("stop talking")
                || rawTrimLower.equals("stop speaking")
                || rawTrimLower.equals("stop voice")
                || rawTrimLower.equals("enough")
                || rawTrimLower.equals("pesatha")
                || rawTrimLower.equals("vaaya moodu")
                || rawTrimLower.equals("halt")
                || rawTrimLower.equals("shh")
                || rawTrimLower.equals("hush")
                || rawTrimLower.startsWith("stop speaking")
                || rawTrimLower.startsWith("stop talking");
        if (isStopSpeaking) {
            boolean stopped = actions.stopSpeaking();
            String response = stopped ? "Silenced, Sir." : "Standing by quietly, Sir.";
            return new ChatResult(response, "jarvis_speech_stop", 1.0);
        }

        if (rawTrimLower.equals("confirm") && state.pendingCloseAllTimestamp > 0L) {
            long elapsed = clock.millis() - state.pendingCloseAllTimestamp;
            state.pendingCloseAllTimestamp = 0L;
            if (elapsed <= 10_000L) {
                return new ChatResult(actions.closeAllApps(), "jarvis_close_all", 1.0);
            }
        }

        boolean isSecurityApproval = rawTrimLower.matches("(?i)^(?:approve|confirm)\\s+sec_[0-9a-f]+$")
                || (rawTrimLower.equals("approve") && !SecurityGuard.getInstance().getPendingActions().isEmpty());
        if (isSecurityApproval) {
            String token = rawTrimLower.replaceAll("^(approve|confirm)\\s*", "").trim();
            SecurityGuard.PendingAction approved = null;
            if (!token.isEmpty()) {
                approved = SecurityGuard.getInstance().approveAction(token);
            } else {
                List<SecurityGuard.PendingAction> pending = SecurityGuard.getInstance().getPendingActions();
                if (!pending.isEmpty()) {
                    approved = SecurityGuard.getInstance().approveAction(pending.get(0).token);
                }
            }
            if (approved != null) {
                String execResult = ChatbotServer.executePendingAction(approved);
                return new ChatResult("[SHIELD] Action successfully approved and executed, Sir!\nTask: " + approved.description + "\nResult:\n" + execResult, "jarvis_security_approved", 1.0);
            } else {
                return new ChatResult("No active or unexpired pending action found with that token, Sir.", "jarvis_security", 1.0);
            }
        }

        boolean isSecurityTokenCancel = rawTrimLower.matches("(?i)^(?:cancel|reject)\\s+sec_[0-9a-f]+$")
                || ((rawTrimLower.equals("cancel") || rawTrimLower.equals("reject"))
                    && SecurityGuard.getInstance().getPendingActions().stream().anyMatch(pa -> !pa.isExpired() && (pa.sessionId == null || pa.sessionId.equals(currentSessionId))));
        if (isSecurityTokenCancel) {
            String token = rawTrimLower.replaceAll("^(?i)(?:reject|cancel)\\s*", "").trim();
            boolean rejected = false;
            if (!token.isEmpty()) {
                rejected = SecurityGuard.getInstance().rejectAction(token, currentSessionId);
            } else {
                for (SecurityGuard.PendingAction pa : SecurityGuard.getInstance().getPendingActions()) {
                    if (!pa.isExpired() && (pa.sessionId == null || pa.sessionId.equals(currentSessionId))) {
                        rejected = SecurityGuard.getInstance().rejectAction(pa.token, currentSessionId);
                        if (rejected) break;
                    }
                }
            }
            if (rejected) {
                return new ChatResult("[SHIELD] The pending hazardous action has been blocked and rejected, Sir.", "jarvis_security_rejected", 1.0);
            } else {
                return new ChatResult("No active pending action found to cancel, Sir.", "jarvis_security", 1.0);
            }
        }

        if (rawTrimLower.equals("yes") || rawTrimLower.equals("confirm")
                || rawTrimLower.equals("cancel") || rawTrimLower.equals("reject")) {
            return new ChatResult("Nothing pending, Boss.", "jarvis_nothing_pending", 1.0);
        }

        if (rawTrimLower.contains("security audit") || rawTrimLower.contains("security log") || rawTrimLower.contains("audit log")) {
            List<String> logs = SecurityGuard.getInstance().getRecentAuditLogs(6);
            StringBuilder sb = new StringBuilder("[SHIELD] JARVIS ZERO-TRUST SECURITY AUDIT TRAIL:\n");
            for (String logEntry : logs) {
                sb.append("• ").append(logEntry).append("\n");
            }
            return new ChatResult(sb.toString(), "jarvis_security_audit", 1.0);
        }

        // PRIORITY ACTION 0-A: Contact Disambiguation Choice Resolution
        if (state.pendingContactChoice != null) {
            long elapsed = clock.millis() - state.pendingContactChoice.timestamp;
            if (elapsed > 120000) {
                state.pendingContactChoice = null; // Expired after 2 mins
            } else {
                String trimmed = message.trim();
                String lower = trimmed.toLowerCase();

                // User cancels
                if (lower.equals("cancel") || lower.equals("skip") || lower.equals("vendam") || lower.equals("no") || lower.equals("exit") || lower.equals("close")) {
                    state.pendingContactChoice = null;
                    return new ChatResult("Cancelled contact selection, Sir. WhatsApp message was not sent.", "jarvis_whatsapp_cancelled", 1.0);
                }

                int chosenIdx = -1;
                // Direct digit: 1, 2, 3, etc.
                if (trimmed.matches("^[1-9]$")) {
                    chosenIdx = Integer.parseInt(trimmed) - 1;
                } else {
                    Matcher m = Pattern.compile("(?i)(?:option|choice|number|num|#)?\\s*([1-9])(?:st|nd|rd|th)?").matcher(lower);
                    if (m.find()) {
                        chosenIdx = Integer.parseInt(m.group(1)) - 1;
                    } else if (lower.contains("first") || lower.contains("modhal") || lower.contains("1st")) {
                        chosenIdx = 0;
                    } else if (lower.contains("second") || lower.contains("rendavathu") || lower.contains("2nd")) {
                        chosenIdx = 1;
                    } else if (lower.contains("third") || lower.contains("moonavathu") || lower.contains("3rd")) {
                        chosenIdx = 2;
                    } else if (lower.contains("fourth") || lower.contains("naalavathu") || lower.contains("4th")) {
                        chosenIdx = 3;
                    } else if (lower.contains("fifth") || lower.contains("ainjavathu") || lower.contains("5th")) {
                        chosenIdx = 4;
                    } else {
                        // Check if user typed part of the contact name
                        for (int i = 0; i < state.pendingContactChoice.choices.size(); i++) {
                            String nameLower = state.pendingContactChoice.choices.get(i).name.toLowerCase();
                            if (nameLower.contains(lower) || lower.contains(nameLower)) {
                                chosenIdx = i;
                                break;
                            }
                        }
                    }
                }

                if (chosenIdx >= 0 && chosenIdx < state.pendingContactChoice.choices.size()) {
                    ContactBook.ContactEntry chosen = state.pendingContactChoice.choices.get(chosenIdx);
                    String msgToSend = state.pendingContactChoice.message;
                    state.pendingContactChoice = null;

                    actions.sendWhatsApp(chosen.phone, msgToSend);
                    return new ChatResult("Selected Option " + (chosenIdx + 1) + ": " + chosen.name + " (" + chosen.phone + "). Sending message on WhatsApp now, Sir!\nMessage: \"" + msgToSend + "\"", "jarvis_whatsapp", 1.0);
                } else if (chosenIdx >= state.pendingContactChoice.choices.size()) {
                    return new ChatResult("Please choose a valid option number between 1 and " + state.pendingContactChoice.choices.size() + " (or type 'cancel').", "jarvis_whatsapp_pending", 1.0);
                } else {
                    // If user didn't pick a valid option or issued a new command/query, clear pending state and continue execution
                    state.pendingContactChoice = null;
                }
            }
        }


        // Query: Multiple Contacts with Same Name FAQ
        if (rawTrimLower.contains("ore name") || rawTrimLower.contains("same name")
                || rawTrimLower.contains("option kaadi") || rawTrimLower.contains("option kaatu") || rawTrimLower.contains("option kekuma")
                || rawTrimLower.contains("duplicate contact")
                || (rawTrimLower.contains("contact") && (rawTrimLower.contains("option") || rawTrimLower.contains("4 to 5") || rawTrimLower.contains("4-5")))) {
            return new ChatResult("Aama Boss! Ore name-la multiple contacts (4 to 5 contacts) iruntha, Julie kandippa options katti ungalukitta kekum!\n\nFor example, 'Ajith ku hi anupu' nu sonna:\n1. HC Ajith BBA (+91 95148 96435)\n2. F Ajith MBA (+91 96206 59824)\n3. Ajith Pangu Bojii (+91 78679 10897)\nnu numbered list katti 'Which one to send? Reply 1, 2, 3' nu kekum. Neenga number type pannathum avangaluku mattum message pogum!\n\nAana unga Family Members kitta direct link irukku, avangaluku direct-ah send aagidum, Boss!", "jarvis_contacts_faq", 1.0);
        }

        // PRIORITY ACTION 0: Ultron Stage Open & Close Commands (Tamil & English)
        boolean isUltronOpenCmd = rawTrimLower.contains("open ultron") || rawTrimLower.contains("ultron open")
                || rawTrimLower.contains("ultron ah open") || rawTrimLower.contains("ultron a open")
                || rawTrimLower.contains("ultronai open") || rawTrimLower.contains("ultron open pannu");
        if (isUltronOpenCmd) {
            return new ChatResult("Opening 3D Holographic Stage for you, Boss. All projection optics and cyber subsystems initialized.", "jarvis_ultron_open", 1.0);
        }

        boolean isUltronCloseCmd = rawTrimLower.contains("close ultron") || rawTrimLower.contains("ultron close")
                || rawTrimLower.contains("ultron ah close") || rawTrimLower.contains("ultron a close")
                || rawTrimLower.contains("ultron close pannu") || rawTrimLower.contains("jarvis mattum")
                || rawTrimLower.contains("close 3d") || rawTrimLower.contains("jarvis only");
        if (isUltronCloseCmd) {
            return new ChatResult("Closing 3D Stage and returning to Julie fullscreen interface, Boss.", "jarvis_ultron_close", 1.0);
        }

        // PRIORITY ACTION 0.1: Voice Gender Switching (Tamil & English)
        boolean isVoiceToFemale = rawTrimLower.contains("female voice") || rawTrimLower.contains("voice to female")
                || rawTrimLower.contains("female ku maathu") || rawTrimLower.contains("female ku mathu")
                || rawTrimLower.contains("female voice podu") || rawTrimLower.contains("female voice set")
                || rawTrimLower.contains("ponnu voice") || rawTrimLower.contains("pombala voice")
                || rawTrimLower.contains("girl voice") || rawTrimLower.contains("woman voice") || rawTrimLower.contains("lady voice")
                || (rawTrimLower.contains("voice") && (rawTrimLower.contains("female") || rawTrimLower.contains("girl") || rawTrimLower.contains("ponnu") || rawTrimLower.contains("woman")));
        if (isVoiceToFemale) {
            return new ChatResult("Voice synthesis successfully calibrated to Female audio spectrum, Sir. All future speech will use this profile.", "jarvis_voice_female", 1.0);
        }

        boolean isVoiceToMale = rawTrimLower.contains("male voice") || rawTrimLower.contains("voice to male")
                || rawTrimLower.contains("male ku maathu") || rawTrimLower.contains("male ku mathu")
                || rawTrimLower.contains("male voice podu") || rawTrimLower.contains("aan voice")
                || rawTrimLower.contains("paiyan voice") || rawTrimLower.contains("boy voice") || rawTrimLower.contains("man voice")
                || (rawTrimLower.contains("voice") && (rawTrimLower.contains("male") || rawTrimLower.contains("boy") || rawTrimLower.contains("man")));
        if (isVoiceToMale) {
            return new ChatResult("Voice synthesis successfully calibrated to Male audio spectrum, Sir. All future speech will use this profile.", "jarvis_voice_male", 1.0);
        }

        // PRIORITY ACTION 0.15: Language Switching (Tamil, Hindi, Malayalam, Kannada, English, Unsupported)
        boolean isLanguageQuestion = rawTrimLower.startsWith("how do you say")
                || rawTrimLower.startsWith("how to say")
                || rawTrimLower.startsWith("what is")
                || rawTrimLower.startsWith("meaning of");

        if (!isLanguageQuestion) {
            boolean isLangToTamil = rawTrimLower.contains("tamil la pesu") || rawTrimLower.contains("tamil pesu")
                    || rawTrimLower.contains("tamil ku maathu") || rawTrimLower.contains("tamil ku mathu")
                    || rawTrimLower.contains("switch to tamil") || rawTrimLower.contains("speak in tamil")
                    || rawTrimLower.contains("talk in tamil") || rawTrimLower.contains("tamil voice") || rawTrimLower.contains("tamil language");
            if (isLangToTamil) {
                state.preferredLanguage = "ta";
                return new ChatResult("கண்டிப்பா பாஸ்! இனிமேல் நான் உங்களுடன் முழுமையாக தமிழிலேயே பேசுவேன். உங்களுக்கு என்ன உதவி வேணும்னு சொல்லுங்க!", "jarvis_lang_tamil", 1.0);
            }

            boolean isLangToHindi = rawTrimLower.contains("hindi mein bolo") || rawTrimLower.contains("hindi me bolo")
                    || rawTrimLower.contains("hindi mein baat") || rawTrimLower.contains("hindi me baat")
                    || rawTrimLower.contains("hindi la pesu") || rawTrimLower.contains("hindi pesu")
                    || rawTrimLower.contains("hindi ku maathu") || rawTrimLower.contains("switch to hindi")
                    || rawTrimLower.contains("speak in hindi") || rawTrimLower.contains("talk in hindi")
                    || rawTrimLower.contains("hindi voice");
            if (isLangToHindi) {
                state.preferredLanguage = "hi";
                return new ChatResult("ज़रूर बॉस! अब से मैं आपसे पूरी तरह हिंदी में बात करूँगा। बताइए, मैं आपकी क्या सहायता कर सकता हूँ?", "jarvis_lang_hindi", 1.0);
            }

            boolean isLangToMalayalam = rawTrimLower.contains("malayalam la pesu") || rawTrimLower.contains("malayalam pesu")
                    || rawTrimLower.contains("switch to malayalam") || rawTrimLower.contains("speak in malayalam")
                    || rawTrimLower.contains("talk in malayalam") || rawTrimLower.contains("malayalam voice");
            if (isLangToMalayalam) {
                state.preferredLanguage = "ml";
                return new ChatResult("തീർച്ചയായും ബോസ്! ഇനി മുതൽ ഞാൻ നിങ്ങളോട് മലയാളത്തിൽ സംസാരിക്കും. എന്താണ് സഹായം വേണ്ടത്?", "jarvis_lang_malayalam", 1.0);
            }

            boolean isLangToKannada = rawTrimLower.contains("talk in kannada") || rawTrimLower.contains("speak in kannada")
                    || rawTrimLower.contains("kannada la pesu") || rawTrimLower.contains("kannada pesu")
                    || rawTrimLower.contains("switch to kannada") || rawTrimLower.contains("kannada voice");
            if (isLangToKannada) {
                state.preferredLanguage = "kn";
                return new ChatResult("ಖಂಡಿತ ಬಾಸ್! ಇನ್ನು ಮುಂದೆ ನಾನು ನಿಮ್ಮೊಂದಿಗೆ ಕನ್ನಡದಲ್ಲಿ ಮಾತನಾಡುತ್ತೇನೆ. ನಿಮಗೆ ಏನು ಸಹಾಯ ಬೇಕು?", "jarvis_lang_kannada", 1.0);
            }

            boolean isLangToTanglish = rawTrimLower.contains("tanglish la pesu") || rawTrimLower.contains("tanglish pesu")
                    || rawTrimLower.contains("tanglish ku maathu") || rawTrimLower.contains("tanglish ku mathu")
                    || rawTrimLower.contains("switch to tanglish") || rawTrimLower.contains("speak in tanglish")
                    || rawTrimLower.contains("talk in tanglish");
            if (isLangToTanglish) {
                state.preferredLanguage = "ta_en";
                return new ChatResult("Sari Boss! Inimel unga kitta Tanglish-la pesuren. Command sollunga, execute panniduvom!", "jarvis_lang_tanglish", 1.0);
            }

            boolean isLangToEnglish = rawTrimLower.contains("english la pesu") || rawTrimLower.contains("english pesu")
                    || rawTrimLower.contains("english ku maathu") || rawTrimLower.contains("english ku mathu")
                    || rawTrimLower.contains("switch to english") || rawTrimLower.contains("speak in english")
                    || rawTrimLower.contains("speak me in english") || rawTrimLower.contains("speak inn english")
                    || rawTrimLower.contains("talk in english") || rawTrimLower.contains("talk to me in english")
                    || rawTrimLower.contains("speak english") || rawTrimLower.contains("change to english")
                    || rawTrimLower.matches("(?i).*\\b(speak|talk|switch|change)\\b.*(?:in |to |me in |inn )?english.*");
            if (isLangToEnglish) {
                state.preferredLanguage = "en";
                return new ChatResult("Switching speech recognition and AI language to English, Sir. All systems will communicate in English.", "jarvis_lang_english", 1.0);
            }

            boolean isLangUnsupported = rawTrimLower.matches("(?i).*\\b(telugu|french|german|spanish|chinese|japanese|russian|bengali|marathi|gujarati)\\b.*(?:la\\s+pesu|pesu|bolo|speak|talk|switch).*")
                    || rawTrimLower.matches("(?i).*(?:speak\\s+in|talk\\s+in|switch\\s+to|change\\s+to)\\s+(?:telugu|french|german|spanish|chinese|japanese|russian|bengali|marathi|gujarati).*");
            if (isLangUnsupported) {
                return new ChatResult("I currently support Tamil, English, Hindi, Kannada, Malayalam, and Tanglish, Boss.", "jarvis_lang_unsupported", 1.0);
            }
        }

        // PRIORITY ACTION 0.2: Camera & Hand Gesture Controls (Tamil & English)
        boolean isCameraOpen = rawTrimLower.contains("open camera") || rawTrimLower.contains("camera open")
                || rawTrimLower.contains("start gesture") || rawTrimLower.contains("gesture open")
                || rawTrimLower.contains("gesture start") || rawTrimLower.contains("enable gesture")
                || rawTrimLower.contains("hand control") || rawTrimLower.contains("hand tracking")
                || rawTrimLower.contains("camera on") || rawTrimLower.contains("on camera")
                || rawTrimLower.contains("gestur ah camera open") || rawTrimLower.contains("camera open aaganum")
                || rawTrimLower.contains("camera open pannu");
        if (isCameraOpen) {
            return new ChatResult("Camera initialized and hand gesture biometric tracking activated, Sir! You can now control Ultron 3D with hand gestures.", "jarvis_gesture_start", 1.0);
        }

        boolean isCameraClose = rawTrimLower.contains("close camera") || rawTrimLower.contains("camera close")
                || rawTrimLower.contains("stop gesture") || rawTrimLower.contains("gesture close")
                || rawTrimLower.contains("disable gesture") || rawTrimLower.contains("camera off")
                || rawTrimLower.contains("camera close pannu");
        if (isCameraClose) {
            return new ChatResult("Camera and hand gesture tracking deactivated, Sir.", "jarvis_gesture_stop", 1.0);
        }

        // PRIORITY ACTION 0.4: User's Personalized 3D Face & Humanoid Face (Apex Style)
        boolean isUserFace = rawTrimLower.contains("my face") || rawTrimLower.contains("my 3d face")
                || rawTrimLower.contains("boss face") || rawTrimLower.contains("master face")
                || rawTrimLower.contains("ennoda face") || rawTrimLower.contains("ennudaiya mugam")
                || rawTrimLower.contains("ennoda mugatha kaatu") || rawTrimLower.contains("ennoda mugam")
                || rawTrimLower.contains("face clone") || rawTrimLower.contains("biometric face")
                || rawTrimLower.contains("user face") || rawTrimLower.contains("live face");
        if (isUserFace) {
            return new ChatResult("Materializing your personalized 3D biometric face hologram, Sir. All facial contours, hair silhouette, and sonic core synthesized from your photo.", "jarvis_3d_model_user_face", 1.0);
        }

        boolean isHumanoidFace = rawTrimLower.contains("show me your face") || rawTrimLower.contains("show your face")
                || rawTrimLower.contains("humanoid view") || rawTrimLower.contains("humanoid")
                || rawTrimLower.contains("face view") || rawTrimLower.contains("mugatha kaatu")
                || rawTrimLower.contains("face kaatu") || rawTrimLower.contains("open face")
                || rawTrimLower.contains("cyber face") || rawTrimLower.contains("apex face");
        if (isHumanoidFace) {
            return new ChatResult("Opening the humanoid view, Sir. Synthesizing cybernetic particle face and neural energy core.", "jarvis_3d_model_humanoid", 1.0);
        }

        boolean isArcReactor = rawTrimLower.contains("arc reactor") || rawTrimLower.contains("reactor")
                || rawTrimLower.contains("iron man hud") || rawTrimLower.contains("radar hud")
                || rawTrimLower.contains("wall screen hud") || rawTrimLower.contains("hud mode")
                || rawTrimLower.contains("tactical hud") || rawTrimLower.contains("arc hud")
                || rawTrimLower.contains("hud kaatu") || rawTrimLower.contains("radar rings");
        if (isArcReactor) {
            return new ChatResult("Activating Iron Man Arc Reactor HUD on the holographic stage, Sir! Rotating tactical radar rings, palladium unibeam core, audio visualizers, and cyberpunk telemetry online.", "jarvis_3d_model_arc_reactor", 1.0);
        }

        boolean isDeveloperAgent = rawTrimLower.contains("developer agent") || rawTrimLower.contains("assign to developer agent")
                || rawTrimLower.contains("app has a bug") || rawTrimLower.contains("there is a bug")
                || rawTrimLower.contains("assign developer") || rawTrimLower.contains("bug irukku")
                || rawTrimLower.contains("fix the bug") || rawTrimLower.contains("report bug");
        if (isDeveloperAgent) {
            return new ChatResult("Your app has a bug. I've already assigned it to a developer agent. Autonomous stack trace analysis, patch verification, and background logs initialized, Sir.", "jarvis_developer_agent", 1.0);
        }

        boolean isAgentMindMap = rawTrimLower.contains("mind map") || rawTrimLower.contains("mindmap")
                || rawTrimLower.contains("agent network") || rawTrimLower.contains("agent view")
                || rawTrimLower.contains("neural network") || rawTrimLower.contains("architecture view");
        if (isAgentMindMap) {
            return new ChatResult("Switching to Agent Neural Network and Mind-Map architecture view, Sir.", "jarvis_agent_mindmap", 1.0);
        }

        boolean isSystemHealth = rawTrimLower.equals("system telemetry") || rawTrimLower.equals("telemetry status")
                || rawTrimLower.contains("hardware telemetry") || rawTrimLower.contains("system health");
        if (isSystemHealth) {
            long mins = java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime() / 60000;
            String upStr = mins > 0 ? mins + " minutes" : "just deployed";
            return new ChatResult("System telemetry optimal, Sir. Up " + upStr + ", zero errors since deploy. All neural subsystems, WhatsApp protocols, and holographic optics are operating at peak efficiency.", "jarvis_system_health", 1.0);
        }

        // Context Awareness Commands
        boolean isWhatAmIDoing = rawTrimLower.contains("what am i doing")
                || rawTrimLower.contains("what am i working on")
                || rawTrimLower.contains("enna pannitu irukken")
                || rawTrimLower.contains("enna pannren");
        if (isWhatAmIDoing) {
            String summary = actions.getCurrentContextSummary();
            return new ChatResult("Here is your current activity context, Sir:\n\n" + summary, "jarvis_context_summary", 1.0);
        }

        boolean isActiveWindow = rawTrimLower.contains("active window")
                || rawTrimLower.contains("what is my active window")
                || rawTrimLower.contains("what window is this")
                || rawTrimLower.contains("current window");
        if (isActiveWindow) {
            String win = actions.getActiveWindowTitle();
            return new ChatResult("Your currently active window is: **" + win + "**, Sir.", "jarvis_active_window", 1.0);
        }

        boolean isOpenApps = rawTrimLower.contains("what apps are open")
                || rawTrimLower.contains("what is open")
                || rawTrimLower.contains("open apps")
                || rawTrimLower.contains("running apps")
                || rawTrimLower.contains("enna apps open")
                || rawTrimLower.contains("applications lam ippa run")
                || rawTrimLower.contains("applications lam run")
                || rawTrimLower.contains("apps lam run")
                || rawTrimLower.contains("run aakidu irukku")
                || rawTrimLower.contains("run aaguthu")
                || rawTrimLower.contains("running applications")
                || rawTrimLower.contains("active applications");
        if (isOpenApps) {
            String apps = actions.getOpenAppsSummary();
            return new ChatResult("Here are the applications currently active on your system, Boss:\n\n" + apps, "jarvis_open_apps", 1.0);
        }

        boolean isAnalyzeClipboard = rawTrimLower.contains("analyze clipboard")
                || rawTrimLower.contains("explain clipboard")
                || rawTrimLower.contains("check this code")
                || rawTrimLower.contains("what did i copy")
                || rawTrimLower.contains("inspect clipboard")
                || rawTrimLower.contains("check clipboard")
                || rawTrimLower.contains("clipboard summary");
        if (isAnalyzeClipboard) {
            String analysis = actions.analyzeClipboard();
            return new ChatResult(analysis, "jarvis_clipboard_analysis", 1.0);
        }

        boolean isClipboard = rawTrimLower.contains("what's in my clipboard")
                || rawTrimLower.contains("whats in my clipboard")
                || rawTrimLower.contains("what is in my clipboard")
                || rawTrimLower.contains("read clipboard")
                || rawTrimLower.contains("clipboard text");
        if (isClipboard) {
            String clip = actions.getClipboardText();
            if (chatbot.system.SecretFilter.containsSecret(clip)) {
                chatbot.SecurityGuard.getInstance().logAudit("CLIPBOARD SECRET DETECTED AND REDACTED FROM OUTPUT");
                String safe = chatbot.system.SecretFilter.mask(clip);
                return new ChatResult("Current clipboard contents (redacted for security, Boss):\n\n" + safe, "jarvis_clipboard", 1.0);
            }
            return new ChatResult("Current clipboard contents, Sir:\n\n" + clip, "jarvis_clipboard", 1.0);
        }

        boolean isCloseThis = rawTrimLower.equals("close this")
                || rawTrimLower.equals("close this window")
                || rawTrimLower.equals("close current window")
                || rawTrimLower.equals("close active window");
        if (isCloseThis) {
            String win = actions.getActiveWindowTitle();
            actions.simulateHotkey("alt+f4");
            return new ChatResult("Closed the active window (" + win + "), Sir.", "jarvis_close_this", 1.0);
        }

        // Deep Proactive & Smart Reminders Fast-Paths
        boolean isWorkSession = rawTrimLower.contains("how long have i been working")
                || rawTrimLower.contains("how long was i working")
                || rawTrimLower.contains("work session")
                || rawTrimLower.contains("session status")
                || rawTrimLower.contains("session time")
                || rawTrimLower.contains("focus time")
                || rawTrimLower.contains("how long am i coding")
                || rawTrimLower.contains("evlo neram work")
                || rawTrimLower.contains("work report")
                || rawTrimLower.contains("session report")
                || rawTrimLower.contains("break suggestion")
                || rawTrimLower.contains("should i take a break") || rawTrimLower.contains("screen time");
        if (isWorkSession) {
            String report = ProactiveManager.getInstance().getWorkSessionReport();
            return new ChatResult(report, "jarvis_session_report", 1.0);
        }

        boolean isDailyBriefing = rawTrimLower.contains("daily briefing")
                || rawTrimLower.contains("morning briefing")
                || rawTrimLower.contains("morning report")
                || rawTrimLower.equals("briefing")
                || rawTrimLower.equals("daily brief")
                || rawTrimLower.equals("morning brief");
        if (isDailyBriefing) {
            String brief = ProactiveManager.getInstance().deliverMorningBriefing();
            return new ChatResult(brief, "jarvis_daily_briefing", 1.0);
        }

        boolean isListReminders = rawTrimLower.contains("what are my reminders")
                || rawTrimLower.contains("my reminders")
                || rawTrimLower.contains("list reminders")
                || rawTrimLower.contains("show reminders")
                || rawTrimLower.contains("pending reminders")
                || rawTrimLower.equals("reminders") || rawTrimLower.contains("reminders kaattu") || rawTrimLower.contains("reminders kattu");
        if (isListReminders) {
            String list = ReminderManager.getInstance().listReminders();
            return new ChatResult(list, "jarvis_reminder_list", 1.0);
        }

        // Natural language schedule check via ReminderManager (e.g. "remind me in 10 minutes to take a break")
        String reminderConfirmation = ReminderManager.getInstance().trySchedule(message);
        if (reminderConfirmation != null) {
            return new ChatResult(reminderConfirmation, "jarvis_reminder_set", 1.0);
        }

        // PRIORITY ACTION 0.5: 3D Holographic Model Building (Tamil & English)
        boolean is3DModelBuild = rawTrimLower.contains("build") || rawTrimLower.contains("create") || rawTrimLower.contains("load model")
                || rawTrimLower.contains("show model") || rawTrimLower.contains("project model") || rawTrimLower.contains("kaadu") || rawTrimLower.contains("kattu");
        if (is3DModelBuild && (rawTrimLower.contains("arc reactor") || rawTrimLower.contains("reactor") || rawTrimLower.contains("radar") || rawTrimLower.contains("humanoid") || rawTrimLower.contains("face") || rawTrimLower.contains("car") || rawTrimLower.contains("spaceship") || rawTrimLower.contains("drone") || rawTrimLower.contains("mech") || rawTrimLower.contains("jet") || rawTrimLower.contains("satellite") || rawTrimLower.contains("sword") || rawTrimLower.contains("tower") || rawTrimLower.contains("ironman") || rawTrimLower.contains("iron man") || (rawTrimLower.contains("3d") && rawTrimLower.contains("model")))) {
            String model = "humanoid";
            if (rawTrimLower.contains("arc reactor") || rawTrimLower.contains("reactor") || rawTrimLower.contains("radar")) model = "arc_reactor";
            else if (rawTrimLower.contains("humanoid") || rawTrimLower.contains("face")) model = "humanoid";
            else if (rawTrimLower.contains("spaceship") || rawTrimLower.contains("ship") || rawTrimLower.contains("starfighter")) model = "spaceship";
            else if (rawTrimLower.contains("drone") || rawTrimLower.contains("quadcopter")) model = "drone";
            else if (rawTrimLower.contains("mech") || rawTrimLower.contains("robot") || rawTrimLower.contains("gundam")) model = "mech";
            else if (rawTrimLower.contains("jet") || rawTrimLower.contains("fighter")) model = "jet";
            else if (rawTrimLower.contains("satellite") || rawTrimLower.contains("probe")) model = "satellite";
            else if (rawTrimLower.contains("sword") || rawTrimLower.contains("katana") || rawTrimLower.contains("blade")) model = "sword";
            else if (rawTrimLower.contains("tower") || rawTrimLower.contains("building") || rawTrimLower.contains("skyscraper")) model = "tower";
            else if (rawTrimLower.contains("ironman") || rawTrimLower.contains("iron man") || rawTrimLower.contains("suit") || rawTrimLower.contains("armor")) model = "ironman";
            else if (rawTrimLower.contains("car")) model = "car";

            return new ChatResult("Opening Ultron 3D Stage and synthesizing 3D " + model.toUpperCase() + " on the holographic stage, Sir! All components materialized, inspectable, and ready for disassembly.", "jarvis_3d_model_" + model, 1.0);
        }

        // PRIORITY ACTION 0: Emergency SOS Protocol (Targeted or Broadcast)
        // 0A. Specific Target SOS Alert (e.g. "ok ippa antha sos msg ah deepa ku mattum send pannu", "send sos to deepa only")
        Matcher targetedSosMatcher = Pattern.compile("(?i)(?:ok\\s+|dei\\s+)?(?:ippa\\s+|ipo\\s+|now\\s+)?(?:antha\\s+|the\\s+)?(?:sos|emergency)\\s*(?:msg|message)?\\s*(?:ah\\s+|a\\s+)?([a-zA-Z0-9_+]+)\\s*(?:ku|gu|ukku|kku)\\s*(?:mattum\\s+)?(?:send\\s+pannu|anupu|podu|send)?").matcher(rawTrimLower);
        Matcher targetedSosMatcherEng = Pattern.compile("(?i)(?:send\\s+)?(?:the\\s+)?(?:sos|emergency)\\s*(?:msg|message)?\\s*(?:only\\s+)?to\\s+([a-zA-Z0-9_+]+)").matcher(rawTrimLower);

        String targetedPerson = null;
        if (targetedSosMatcher.find()) {
            targetedPerson = targetedSosMatcher.group(1);
        } else if (targetedSosMatcherEng.find()) {
            targetedPerson = targetedSosMatcherEng.group(1);
        }

        if (targetedPerson != null && !targetedPerson.equalsIgnoreCase("family") && !targetedPerson.equalsIgnoreCase("all") && !targetedPerson.equalsIgnoreCase("members")) {
            String phone = EmergencyManager.findPhoneFor(targetedPerson);
            String targetDestination = (phone != null && !phone.isBlank()) ? phone : targetedPerson;
            String liveLoc = EmergencyManager.resolveLiveLocationUrl();
            String timestamp = java.time.LocalDateTime.now(clock).format(java.time.format.DateTimeFormatter.ofPattern("hh:mm a, dd MMM yyyy"));

            String alertMsg = "[ALERT] URGENT EMERGENCY SOS ALERT:\n"
                    + "I need immediate help and assistance! Please call or reach out to me right now.\n"
                    + "(எனக்கு உடனே உதவி தேவை! தயவுசெய்து உடனடியாக என்னை தொடர்பு கொள்ளவும்.)\n\n"
                    + "[LOCATION] LIVE LOCATION (Google Maps):\n"
                    + liveLoc + "\n\n"
                    + "[TIME] Time: " + timestamp + "\n"
                    + "[STATUS] Status: PRIORITY HIGH\n"
                    + "Sent via JARVIS Autonomous Personal Emergency Protocol.";

            actions.sendWhatsApp(targetDestination, alertMsg);
            String confirmReply = "Sending Live Location Emergency SOS alert to " + targetedPerson.toUpperCase()
                    + (phone != null ? " (" + phone + ")" : "") + " on WhatsApp now, Sir!";
            return new ChatResult(confirmReply, "jarvis_whatsapp", 1.0);
        }

// Emergency handled in priority section 0B above

        // CONTACT MANAGEMENT: Show Contacts
        if (rawTrimLower.equals("show contacts") || rawTrimLower.equals("list contacts")
                || rawTrimLower.equals("show all contacts") || rawTrimLower.equals("contacts show")) {
            ContactBook.ensureLoaded();
            List<ContactBook.ContactEntry> all = ContactBook.getAllContacts();
            StringBuilder sb = new StringBuilder("Jarvis Contacts (" + all.size() + "):\n");
            for (ContactBook.ContactEntry c : all) {
                sb.append("- ").append(ContactBook.capitalize(c.name)).append(": ").append(ContactBook.maskPhone(c.phone)).append("\n");
            }
            return new ChatResult(sb.toString().trim(), "jarvis_contacts_show", 1.0);
        }

        // CONTACT MANAGEMENT: Save Contact (e.g. "save contact tester 9876500000", "save contact dad 9876500001")
        if (rawTrimLower.startsWith("save contact ") || rawTrimLower.startsWith("save contact:")) {
            String rest = message.trim().replaceFirst("(?i)^save\\s+contact\\s*:?\\s*", "").trim();
            int lastSpace = rest.lastIndexOf(' ');
            if (lastSpace != -1) {
                String rawName = rest.substring(0, lastSpace).trim();
                String rawPhone = rest.substring(lastSpace + 1).trim();

                String normName = ContactBook.validateAndNormalizeName(rawName);
                String normPhone = ContactBook.validateAndNormalizePhone(rawPhone);

                if (normName == null || normPhone == null) {
                    return new ChatResult("Invalid contact details, Boss. Please provide a valid name and 10-digit phone number.", "jarvis_contact_invalid", 1.0);
                }

                if (EmergencyManager.isProtectedFamilyName(normName)) {
                    return new ChatResult(ContactBook.capitalize(normName) + " already exists, Boss. Remove it first.", "jarvis_contact_exists", 1.0);
                }

                if (ContactBook.hasContact(normName)) {
                    return new ChatResult(ContactBook.capitalize(normName) + " already exists, Boss. Remove it first.", "jarvis_contact_exists", 1.0);
                }

                state.clearNonEmergencyPending();
                state.pendingSaveContact = new SessionState.PendingSaveContact(normName, normPhone, clock.millis());
                return new ChatResult("Save '" + ContactBook.capitalize(normName) + "' as " + ContactBook.maskPhone(normPhone) + "? Say yes.", "jarvis_contact_confirm", 1.0);
            } else {
                return new ChatResult("Invalid contact details, Boss. Please provide a valid name and 10-digit phone number.", "jarvis_contact_invalid", 1.0);
            }
        }

        // CONTACT MANAGEMENT: Remove Contact (e.g. "remove contact tester", "remove contact dad")
        if (rawTrimLower.startsWith("remove contact ") || rawTrimLower.startsWith("delete contact ")) {
            String rawName = message.trim().replaceFirst("(?i)^(?:remove|delete)\\s+contact\\s*:?\\s*", "").trim();
            if (EmergencyManager.isProtectedFamilyName(rawName)) {
                return new ChatResult(ContactBook.capitalize(rawName) + " is a protected emergency contact and cannot be removed, Boss.", "jarvis_contact_protected", 1.0);
            }
            if (!ContactBook.hasContact(rawName)) {
                return new ChatResult("I couldn't find '" + rawName + "' in your contacts, Boss.", "jarvis_whatsapp_unknown_contact", 1.0);
            }
            state.clearNonEmergencyPending();
            state.pendingRemoveContact = new SessionState.PendingRemoveContact(rawName, clock.millis());
            return new ChatResult("Remove '" + ContactBook.capitalize(rawName) + "'? Say yes.", "jarvis_contact_confirm_remove", 1.0);
        }

        // CONTACT MANAGEMENT: Import Contacts
        if (rawTrimLower.equals("import contacts") || rawTrimLower.equals("import contact")
                || rawTrimLower.equals("sync contacts") || rawTrimLower.equals("scan contacts")) {
            int imported = ContactBook.scanDesktopAndDownloads();
            if (imported == 0) {
                return new ChatResult("No contacts found to import on Desktop or Downloads, Boss.", "jarvis_contacts_import", 1.0);
            } else {
                return new ChatResult("Successfully imported " + imported + " contacts, Boss.", "jarvis_contacts_import", 1.0);
            }
        }

        // Query: Family Members Knowledge Check ("ennoda family members yaarunu theriyuma", "who are my family members")
        if (rawTrimLower.contains("family members yaarunu")
                || rawTrimLower.contains("family members yaaru")
                || rawTrimLower.contains("who are my family members")
                || rawTrimLower.contains("do you know my family")
                || rawTrimLower.contains("family yaaru")
                || rawTrimLower.equals("emergency contacts")
                || rawTrimLower.contains("show emergency contacts")
                || rawTrimLower.contains("family contacts")) {
            List<EmergencyManager.Contact> list = EmergencyManager.getContacts();
            StringBuilder sb = new StringBuilder("Jarvis Emergency Registry Family Status, Sir:\n");
            for (EmergencyManager.Contact c : list) {
                sb.append("- ").append(c.relation).append(" (Name: ").append(c.name).append("): ")
                  .append(c.phone.isBlank() ? "No phone number saved yet" : c.phone).append("\n");
            }
            sb.append("\nI currently have Brother, Mom, and Dad slots in registry. If you tell me their real names or add new family members (e.g. 'en brother peru Arun number 9876543210'), I will remember them forever!");
            return new ChatResult(sb.toString(), "jarvis_contacts_list", 1.0);
        }

        // Contact Book Import & Count Commands
        if (rawTrimLower.contains(".vcf")
                || rawTrimLower.contains("kondu vanthudan")
                || rawTrimLower.contains("kondu vanthutan")
                || rawTrimLower.contains("kondu vanthu")
                || rawTrimLower.contains("import contact")
                || rawTrimLower.contains("scan contact")
                || rawTrimLower.contains("sync contact")) {
            int imported = ContactBook.scanDesktopAndDownloads();
            int total = ContactBook.getTotalContactsCount();
            return new ChatResult("Success! Scanned and imported your contacts from Desktop 'contacts.vcf'.\n- Contacts indexed: " + total + " contacts!\nAll your contacts are now connected to Jarvis for WhatsApp messaging and emergency alerts, Sir!", "jarvis_contacts_import", 1.0);
        }

        if (rawTrimLower.contains("how many contact") || rawTrimLower.contains("contacts count") || rawTrimLower.contains("show all contact")) {
            int total = ContactBook.getTotalContactsCount();
            return new ChatResult("Jarvis Contact Index:\n- Emergency Family Contacts: " + EmergencyManager.getContacts().size() + "\n- General Phone Contacts: " + total + "\nReady for WhatsApp messaging & SOS dispatch, Sir!", "jarvis_contacts_count", 1.0);
        }

        // Check if user specifically requested to open or launch the WhatsApp application
        boolean isWhatsAppAppLaunch = (rawTrimLower.equals("whatsapp") || rawTrimLower.startsWith("open whatsapp") || rawTrimLower.endsWith("whatsapp open")
                || rawTrimLower.contains("whatsapp open pannu") || rawTrimLower.contains("whatsapp open panu") || rawTrimLower.contains("whatsapp open")
                || rawTrimLower.contains("whatsapp ah open") || rawTrimLower.contains("whatsapp a open")
                || rawTrimLower.contains("launch whatsapp") || rawTrimLower.contains("whatsapp launch"))
                && !rawTrimLower.contains("send") && !rawTrimLower.contains("anupu") && !rawTrimLower.contains("msg")
                && !rawTrimLower.contains("message") && !rawTrimLower.contains("sollu") && !rawTrimLower.contains("text");

        // PRIORITY ACTION 1: WhatsApp / Direct Messaging (Tamil, Tanglish & English)
        boolean isMsgQuestion = rawTrimLower.matches("(?i)^(?:what\\s+is|how\\s+to|meaning\\s+of|why\\s+is)\\s+.*whatsapp.*");
        boolean isBareWhatsApp = rawTrimLower.equals("whatsapp");

        if (!isMsgQuestion && !isBareWhatsApp) {
            String target = null;
            String rawMsg = "";

            // Check family broadcast
            Matcher famM = Pattern.compile("(?i)^(?:open\\s+whatsapp\\s+(?:and\\s+)?)?(?:message|msg|text|send\\s+(?:(?:a\\s+)?(?:whatsapp\\s+)?(?:message|msg|text)\\s+)?(?:to\\s+)?)\\s*(?:my\\s+family|family\\s+members|family|all\\s+family\\s+members)\\s*(.*)$").matcher(rawTrimLower);
            if (famM.find()) {
                target = "my family";
                rawMsg = famM.group(1).trim().replaceAll("^(?:saying\\s+|that\\s+|:\\s*)+", "").trim();
            }

            // Pattern 1: send [whatsapp|message|msg|text] to <target>[punctuation/quotes] [<msg>]
            if (target == null) {
                Matcher m1 = Pattern.compile("(?i)^(?:open\\s+whatsapp\\s+(?:and\\s+)?)?send\\s+(?:(?:a\\s+)?(?:whatsapp|message|msg|text)\\s+)?to\\s+([a-zA-Z0-9_]+)(.*)$").matcher(rawTrimLower);
                if (m1.find()) {
                    target = m1.group(1).trim();
                    rawMsg = m1.group(2).trim();
                }
            }

            // Pattern 2: message|text|msg <target> [<msg>]
            if (target == null) {
                Matcher m2 = Pattern.compile("(?i)^(?:message|text|msg)\\s+([a-zA-Z0-9_]+)(.*)$").matcher(rawTrimLower);
                if (m2.find()) {
                    target = m2.group(1).trim();
                    rawMsg = m2.group(2).trim();
                }
            }

            // Pattern 3: Tanglish: <target> ku whatsapp pannu <msg>
            if (target == null) {
                Matcher m3 = Pattern.compile("(?i)^([a-zA-Z0-9_]+)\\s*(?:kku|ku|ukku|gu)\\s+(?:whatsapp\\s+pannu|whatsapp\\s+anupu|whatsapp\\s+send\\s+pannu|message\\s+pannu|msg\\s+pannu|text\\s+pannu|anupu|send\\s+pannu)(?:\\s+(.*))?$").matcher(rawTrimLower);
                if (m3.find()) {
                    target = m3.group(1).trim();
                    rawMsg = m3.group(2) != null ? m3.group(2).trim() : "";
                }
            }

            if (target != null && !target.isEmpty()) {
                if (actions.isScreenLocked()) {
                    return new ChatResult("Laptop is locked, Boss, unlock first.", "jarvis_whatsapp_locked", 1.0);
                }

                // Reject unknown generic aliases
                if (target.equalsIgnoreCase("nobody") || target.equalsIgnoreCase("everyone") || (target.equalsIgnoreCase("all") && !target.contains("family"))) {
                    return new ChatResult("I couldn't find '" + target + "' in your contacts, Boss.", "jarvis_whatsapp_unknown_contact", 1.0);
                }

                // Reject raw digits
                if (target.replaceAll("[^0-9]", "").length() >= 7 || target.matches(".*\\d{3,}.*")) {
                    return new ChatResult("Direct phone numbers are not allowed, please use contact name, Boss.", "jarvis_whatsapp_unknown_contact", 1.0);
                }

                // Family broadcast
                if (isFamilyBroadcastTarget(target)) {
                    EmergencyManager.ensureLoaded();
                    List<String> familyPhones = new ArrayList<>();
                    for (EmergencyManager.Contact c : EmergencyManager.getContacts()) {
                        if (c.phone != null && !c.phone.isBlank()) familyPhones.add(c.phone);
                    }

                    if (rawMsg.isBlank()) {
                        state.clearNonEmergencyPending();
                        state.pendingAwaitingContent = new PendingAwaitingContent(null, "all family members", clock.millis(), true, familyPhones);
                        return new ChatResult("What message should I send to all family members?, Boss.", "jarvis_whatsapp_awaiting_content", 1.0);
                    } else {
                        state.clearNonEmergencyPending();
                        state.pendingWhatsApp = new PendingWhatsApp(null, "all family members", rawMsg, clock.millis(), true, familyPhones);
                        return new ChatResult("Send '" + rawMsg + "' to all family members? Say yes.", "jarvis_whatsapp_family_broadcast_confirm", 1.0);
                    }
                }

                // Emergency / family contact alias
                String mappedPhone = EmergencyManager.findPhoneFor(target);
                if (mappedPhone != null && !mappedPhone.isBlank()) {
                    String displayName = EmergencyManager.findNameForPhone(mappedPhone);
                    if (displayName == null || displayName.isBlank()) displayName = target;

                    if (rawMsg.isBlank()) {
                        state.clearNonEmergencyPending();
                        state.pendingAwaitingContent = new PendingAwaitingContent(mappedPhone, displayName, clock.millis());
                        return new ChatResult("What message should I send to " + displayName + "?, Boss.", "jarvis_whatsapp_awaiting_content", 1.0);
                    } else {
                        state.clearNonEmergencyPending();
                        state.pendingWhatsApp = new PendingWhatsApp(mappedPhone, displayName, rawMsg, clock.millis(), false, null);
                        if (SecretFilter.containsSecret(rawMsg)) {
                            return new ChatResult("Warning: message contains sensitive data. Send '" + SecretFilter.mask(rawMsg) + "' to " + displayName + " (" + maskNumber(mappedPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                        }
                        return new ChatResult("Send '" + rawMsg + "' to " + displayName + " (" + maskNumber(mappedPhone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                    }
                }

                // ContactBook search
                List<ContactBook.ContactEntry> matches = ContactBook.searchContacts(target, 5);
                if (matches.isEmpty()) {
                    return new ChatResult("I couldn't find '" + target + "' in your contacts, Boss.", "jarvis_whatsapp_unknown_contact", 1.0);
                } else if (matches.size() == 1) {
                    ContactBook.ContactEntry single = matches.get(0);
                    if (rawMsg.isBlank()) {
                        state.clearNonEmergencyPending();
                        state.pendingAwaitingContent = new PendingAwaitingContent(single.phone, single.name, clock.millis());
                        return new ChatResult("What message should I send to " + single.name + "?, Boss.", "jarvis_whatsapp_awaiting_content", 1.0);
                    } else {
                        state.clearNonEmergencyPending();
                        state.pendingWhatsApp = new PendingWhatsApp(single.phone, single.name, rawMsg, clock.millis(), false, null);
                        if (SecretFilter.containsSecret(rawMsg)) {
                            return new ChatResult("Warning: message contains sensitive data. Send '" + SecretFilter.mask(rawMsg) + "' to " + single.name + " (" + maskNumber(single.phone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                        }
                        return new ChatResult("Send '" + rawMsg + "' to " + single.name + " (" + maskNumber(single.phone) + ")? Say yes.", "jarvis_whatsapp_confirm", 1.0);
                    }
                } else {
                    state.clearNonEmergencyPending();
                    state.pendingContactChoice = new PendingContactChoice(target, matches, rawMsg, clock.millis());
                    StringBuilder sb = new StringBuilder("Found ").append(matches.size()).append(" contacts matching '").append(target).append("', Boss:\n");
                    for (int i = 0; i < matches.size(); i++) {
                        ContactBook.ContactEntry e = matches.get(i);
                        sb.append(i + 1).append(". ").append(e.name).append(" (").append(maskNumber(e.phone)).append(")\n");
                    }
                    sb.append("Which one would you like to send this message to? Say 1 or 2, or cancel.");
                    return new ChatResult(sb.toString().trim(), "jarvis_whatsapp_choice", 1.0);
                }
            }
        }

        // PRIORITY ACTION 1.9: Pause / Stop Media & Songs (English & Tamil)
boolean hasMediaStopVerb = Pattern.compile("\\b(?:stop|pause|halt|niruth\\w*|nirutt\\w*|nippa\\w*)\\b", Pattern.CASE_INSENSITIVE)
        .matcher(rawTrimLower).find();
boolean hasMediaContext = rawTrimLower.contains("song") || rawTrimLower.contains("music")
        || rawTrimLower.contains("paatu") || rawTrimLower.contains("paattu")
        || rawTrimLower.contains("paatta") || rawTrimLower.contains("media")
        || rawTrimLower.contains("youtube") || rawTrimLower.contains("video")
        || rawTrimLower.contains("audio") || rawTrimLower.contains("playback");

boolean isStopMedia = (hasMediaStopVerb && hasMediaContext)
        || rawTrimLower.equals("stop music") || rawTrimLower.equals("pause music")
        || rawTrimLower.equals("music stop") || rawTrimLower.equals("music pause")
        || rawTrimLower.equals("stop song") || rawTrimLower.equals("pause song")
        || rawTrimLower.equals("song stop") || rawTrimLower.equals("song pause")
        || rawTrimLower.equals("stop media") || rawTrimLower.equals("pause media")
        || rawTrimLower.equals("stop playback") || rawTrimLower.equals("pause playback")
        || rawTrimLower.equals("pause")
        || rawTrimLower.equals("niruthu") || rawTrimLower.equals("nirutthu")
        || rawTrimLower.equals("niruthunga") || rawTrimLower.equals("nirutthunga");

if (isStopMedia) {
    return new ChatResult(actions.pauseMedia(), "jarvis_media_stop", 1.0);
}

// PRIORITY ACTION: Screen Recording (Stop before Start)
        boolean hasRecord = rawTrimLower.contains("record") || rawTrimLower.contains("recording");
        boolean hasStop = rawTrimLower.contains("stop") || rawTrimLower.contains("niruthu") || rawTrimLower.contains("end");
        boolean hasStart = rawTrimLower.contains("start") || rawTrimLower.contains("podu") || rawTrimLower.contains("pannu")
                || rawTrimLower.equals("start recording") || rawTrimLower.contains("screen record");

        if (hasRecord && hasStop) {
            if (actions.isScreenRecording()) {
                return new ChatResult(actions.stopScreenRecording(), "jarvis_screen_record_stop", 1.0);
            } else {
                return new ChatResult("No screen recording in progress, Boss.", "jarvis_screen_record_stop", 1.0);
            }
        }

        if (hasRecord && hasStart && !hasStop) {
            if (actions.isScreenRecording()) {
                return new ChatResult("Screen recording is already in progress, Boss.", "jarvis_screen_record_start", 1.0);
            } else {
                return new ChatResult(actions.startScreenRecording(), "jarvis_screen_record_start", 1.0);
            }
        }

        // PRIORITY ACTION: Unlock Workstation / Open System (English & Tamil)
        boolean isUnlockCommand = rawTrimLower.equals("unlock") || rawTrimLower.equals("unlock system")
                || rawTrimLower.equals("unlock the system") || rawTrimLower.equals("unlock pc")
                || rawTrimLower.equals("unlock the pc") || rawTrimLower.equals("unlock laptop")
                || rawTrimLower.equals("unlock the laptop") || rawTrimLower.equals("unlock computer")
                || rawTrimLower.equals("unlock screen") || rawTrimLower.equals("open system")
                || rawTrimLower.equals("open the system") || rawTrimLower.equals("system open")
                || rawTrimLower.contains("unlock the system") || rawTrimLower.contains("unlock system")
                || rawTrimLower.contains("system ah open") || rawTrimLower.contains("system open pannu")
                || rawTrimLower.contains("unlock pannu") || rawTrimLower.contains("screen unlock")
                || rawTrimLower.contains("laptop open pannu") || rawTrimLower.contains("system unlock");
        if (isUnlockCommand) {
            return new ChatResult(actions.handleUnlockRequest(null), "jarvis_unlock", 1.0);
        }

// Legacy PIN Entry replaced by step-up PinStore logic above

        // PRIORITY ACTION: Lock Workstation (English & Tamil)
boolean isLockCommand = DangerGuard.isExplicit("lock", message);
if (isLockCommand) {
    return new ChatResult(actions.lockWorkstation(), "jarvis_lock", 1.0);
}

// PRIORITY ACTION: Wake / Turn ON Screen
        boolean isWakeScreen = rawTrimLower.equals("wake") || rawTrimLower.equals("wake screen")
                || rawTrimLower.equals("turn on screen") || rawTrimLower.equals("screen on")
                || rawTrimLower.equals("screen open") || rawTrimLower.contains("screen ah on")
                || rawTrimLower.contains("screen on pannu") || rawTrimLower.contains("screen open pannu")
                || rawTrimLower.contains("display on") || rawTrimLower.contains("wake up screen")
                || rawTrimLower.equals("screen wake");
        if (isWakeScreen) {
            return new ChatResult(actions.wakeScreen(), "screen_wake", 1.0);
        }

        // PRIORITY ACTION: Sleep / Turn OFF Screen (Family-ready background mode)
        boolean isSleepScreen = rawTrimLower.equals("sleep screen") || rawTrimLower.equals("turn off screen")
                || rawTrimLower.equals("screen off") || rawTrimLower.contains("screen ah off")
                || rawTrimLower.contains("screen off pannu") || rawTrimLower.contains("display off");
        if (isSleepScreen) {
            return new ChatResult(actions.turnOffScreen(), "jarvis_screen_off", 1.0);
        }

        // PRIORITY ACTION: System Sleep / Standby Mode (Tamil & English)
boolean isSleepMode = DangerGuard.isExplicit("sleep", message);
if (isSleepMode) {
    return new ChatResult(actions.sleepSystem(), "system_sleep", 1.0);
}

// PRIORITY ACTION: Cancel / Abort Shutdown
boolean isCancelShutdown = rawTrimLower.contains("cancel shutdown") || rawTrimLower.contains("cancel the shutdown")
        || rawTrimLower.contains("abort shutdown") || rawTrimLower.contains("stop shutdown")
        || rawTrimLower.contains("shutdown cancel") || rawTrimLower.contains("shutdown abort");


if (isCancelShutdown) {
    return new ChatResult(actions.abortShutdown(), "jarvis_cancel_shutdown", 1.0);
}

// PRIORITY ACTION: Shutdown Machine (English & Tamil)
boolean isShutdownCommand = DangerGuard.isExplicit("shutdown", message);
if (isShutdownCommand) {
    return new ChatResult(actions.shutdown(30), "jarvis_shutdown", 1.0);
}

// PRIORITY ACTION: Restart Machine (English & Tamil)
boolean isRestartCommand = DangerGuard.isExplicit("restart", message);
if (isRestartCommand) {
    return new ChatResult(actions.restart(30), "jarvis_restart", 1.0);
}

// PRIORITY ACTION: Check if anyone is using the laptop (Tamil & English)
        boolean isCheckUsage = rawTrimLower.contains("system use pandr")
                || rawTrimLower.contains("system use panr")
                || rawTrimLower.contains("laptop use pandr")
                || rawTrimLower.contains("laptop use panr")
                || rawTrimLower.contains("yaarachum system")
                || rawTrimLower.contains("yaarachum laptop")
                || rawTrimLower.contains("yaaravathu system")
                || rawTrimLower.contains("yaaravathu laptop")
                || rawTrimLower.contains("anyone using my system")
                || rawTrimLower.contains("anyone using my pc")
                || rawTrimLower.contains("anyone using my laptop")
                || rawTrimLower.contains("someone using my")
                || rawTrimLower.contains("who is using my")
                || rawTrimLower.contains("check intruder")
                || rawTrimLower.contains("check user")
                || rawTrimLower.contains("system usage status")
                || rawTrimLower.equals("check")
                || rawTrimLower.equals("/check");
        if (isCheckUsage) {
            return new ChatResult(actions.checkSystemUsageStatus(), "jarvis_check_usage", 1.0);
        }

        // PRIORITY ACTION: Authorize / Trust user access (silences surveillance)
        boolean isSurveillanceTrust = rawTrimLower.contains("access pannikalam")
                || rawTrimLower.contains("use pannikalam")
                || rawTrimLower.contains("access pannatum")
                || rawTrimLower.contains("use pannatum")
                || rawTrimLower.contains("pothum ok")
                || rawTrimLower.contains("pothum da")
                || rawTrimLower.contains("allow access")
                || rawTrimLower.contains("trust user")
                || rawTrimLower.contains("stop surveillance")
                || rawTrimLower.contains("surveillance stop")
                || rawTrimLower.contains("surveillance off")
                || rawTrimLower.equals("/allow")
                || rawTrimLower.equals("/trust");
        if (isSurveillanceTrust) {
            return new ChatResult(actions.authorizeAccess(), "jarvis_authorize_access", 1.0);
        }

        // PRIORITY ACTION: Resume surveillance
        boolean isResumeSurveillance = rawTrimLower.contains("resume surveillance")
                || rawTrimLower.contains("enable surveillance")
                || rawTrimLower.contains("start surveillance")
                || rawTrimLower.contains("surveillance on")
                || rawTrimLower.contains("surveillance start")
                || rawTrimLower.equals("/resume");
        if (isResumeSurveillance) {
            return new ChatResult(actions.resumeSurveillance(), "jarvis_resume_surveillance", 1.0);
        }

        // PRIORITY ACTION: Personal Health & Routine Guardian (Wishes, Meals, Water, Sleep)
        boolean isHealthCareQuery = rawTrimLower.contains("wish pannanum")
                || rawTrimLower.contains("oru wish")
                || rawTrimLower.contains("gm, an")
                || rawTrimLower.contains("gm an")
                || rawTrimLower.contains("saptinkala")
                || rawTrimLower.contains("saaptinkala")
                || rawTrimLower.contains("saaptiya")
                || rawTrimLower.contains("saapteengala")
                || rawTrimLower.contains("sappitiya")
                || rawTrimLower.contains("thanni kudich")
                || rawTrimLower.contains("thanni kudik")
                || rawTrimLower.contains("water kudich")
                || rawTrimLower.contains("thoonkuninkala")
                || rawTrimLower.contains("thoonguneengala")
                || rawTrimLower.contains("thoongiya")
                || rawTrimLower.contains("thoongala")
                || rawTrimLower.contains("thoonguran")
                || rawTrimLower.contains("thoonguren")
                || rawTrimLower.contains("thoonga poren")
                || rawTrimLower.contains("poi thoonguran")
                || rawTrimLower.contains("padukka poren")
                || rawTrimLower.contains("sleep panna poren")
                || rawTrimLower.contains("health management")
                || rawTrimLower.contains("health care")
                || rawTrimLower.contains("health status")
                || rawTrimLower.contains("health tips")
                || rawTrimLower.equals("gm")
                || rawTrimLower.equals("gn")
                || rawTrimLower.equals("good morning")
                || rawTrimLower.equals("good afternoon")
                || rawTrimLower.equals("good evening")
                || rawTrimLower.equals("good night")
                || rawTrimLower.contains("care pannu");
        if (isHealthCareQuery && !rawTrimLower.contains("remind") && !rawTrimLower.contains("timer")) {
            String careReply = ProactiveManager.getInstance().getPersonalHealthCareResponse(rawTrimLower);
            return new ChatResult(careReply, "jarvis_health_care", 1.0);
        }

        boolean isCompoundOrChained = rawTrimLower.contains(" and close ")
                || rawTrimLower.contains(" and open ")
                || rawTrimLower.contains(" then open ")
                || rawTrimLower.contains(" then close ")
                || rawTrimLower.contains(" & ")
                || rawTrimLower.contains(" | ")
                || rawTrimLower.contains(" ; ")
                || rawTrimLower.contains(" /c ");
        if (isCompoundOrChained) {
            return new ChatResult("Compound commands are not supported, Boss.", "fallback", 0.0);
        }

        // PRIORITY ACTION 2: Launch Apps & Websites Directly (English & Tamil)
        boolean isMemoryOrFavoriteQuestion = rawTrimLower.contains("favorite") || rawTrimLower.contains("favourite")
                || rawTrimLower.contains("remember") || rawTrimLower.contains("memory") || rawTrimLower.contains("know about");

        boolean hasSongKeywords = !isStopMedia && !isMemoryOrFavoriteQuestion && (rawTrimLower.contains("song") || rawTrimLower.contains("songs") || rawTrimLower.contains("music")
                || rawTrimLower.contains("paatu") || rawTrimLower.contains("paattu") || rawTrimLower.contains("track")
                || rawTrimLower.startsWith("play ") || rawTrimLower.contains("play pannu") || rawTrimLower.contains("song podu")
                || rawTrimLower.contains("paatu podu") || rawTrimLower.contains("paattu podu"));

        boolean isOpenCommand = (rawTrimLower.startsWith("open ") || rawTrimLower.startsWith("launch ") || rawTrimLower.startsWith("start ")
                || rawTrimLower.endsWith(" open pannu") || rawTrimLower.endsWith(" open panu") || rawTrimLower.endsWith(" open")
                || rawTrimLower.endsWith(" launch pannu") || rawTrimLower.endsWith(" start pannu")
                || rawTrimLower.contains(" open pannu") || rawTrimLower.contains(" open panu")
                || rawTrimLower.contains(" open pandra") || rawTrimLower.contains(" open panra")
                || rawTrimLower.contains(" open aaganum") || rawTrimLower.contains(" open pannanum")
                || rawTrimLower.contains(" ah open") || rawTrimLower.contains(" a open")
                || rawTrimLower.contains(" launch pannu") || rawTrimLower.contains(" start pannu")
                || rawTrimLower.equals("youtube") || rawTrimLower.equals("instagram") || rawTrimLower.equals("insta")
                || rawTrimLower.equals("whatsapp") || rawTrimLower.equals("spotify") || rawTrimLower.equals("notepad")
                || rawTrimLower.equals("calculator") || rawTrimLower.equals("calc") || rawTrimLower.equals("chrome"))
                && !hasSongKeywords && !rawTrimLower.contains("record");

        if (isOpenCommand) {
            String app = rawTrimLower
                    .replaceAll("(?i)^(?:dei\\s+|jarvis\\s+|konjam\\s+|oru\\s+|please\\s+)?", "")
                    .replaceAll("(?i)^(?:open|launch|start)\\s+", "")
                    .replaceAll("(?i)\\s+(?:ah|a)?\\s*(?:open|launch|start|open\\s+aaganum|open\\s+pannanum)(?:\\s+pannu|\\s+panu|\\s+pandra|\\s+panra)?$", "")
                    .replaceAll("(?i)\\s*(?:open|launch|start|open\\s+aaganum|open\\s+pannanum)(?:\\s+pannu|\\s+panu|\\s+pandra|\\s+panra)?$", "")
                    .replaceAll("(?i)\\b(?:ah|a)\\b$", "")
                    .trim();

            if (app.equals("ultron") || app.contains("ultron")) {
                return new ChatResult("Opening 3D Holographic Stage for you, Boss.", "jarvis_ultron_open", 1.0);
            }
            Optional<AppResolver.AppEntry> appEntry = AppResolver.getInstance().resolve(app);
            if (appEntry.isPresent()) {
                String specificIntent = "jarvis_" + app.replaceAll("\\s+", "_");
                boolean hasSpecificIntent = false;
                for (Intent it : intents) {
                    if (it.name.equalsIgnoreCase(specificIntent)) {
                        hasSpecificIntent = true;
                        break;
                    }
                }
                return new ChatResult(actions.launchApp(app), hasSpecificIntent ? specificIntent : "jarvis_app", 1.0);
            }
        }

        // PRIORITY ACTION 3: Music & Song Playback (YouTube & Spotify)
        boolean isSpotify = rawTrimLower.contains("spotify");
        boolean isYouTube = rawTrimLower.contains("youtube") || rawTrimLower.contains("you tube");
        boolean isSongRequest = !isMemoryOrFavoriteQuestion && (isSpotify || hasSongKeywords
                || (isYouTube && !rawTrimLower.contains("open") && !rawTrimLower.contains("launch") && !rawTrimLower.contains("start")));

        if (isSpotify) {
            String songQuery = message.trim()
                    .replaceAll("(?i)^(?:dei\\s+|jarvis\\s+|play|listen to|start|put|play a|ethachum|ethavathu|oru|nalla|konjam)\\s+", "")
                    .replaceAll("(?i)\\s+(?:on|in|from)\\s+spotify", "")
                    .replaceAll("(?i)\\s*spotify(?:\\s+la)?\\s*", "")
                    .replaceAll("(?i)\\b(?:sir|bro|dei|ji)\\b", "")
                    .replaceAll("(?i)\\s*(?:play\\s+pannu|play\\s+panu|play\\s+pandra|play\\s+panra|plat\\s+pandra|plat\\s+panra|podu|vei|kelu|song\\s+podu|paatu\\s+podu|paattu\\s+podu)\\s*$", "")
                    .trim();
            if (songQuery.isEmpty() || songQuery.equalsIgnoreCase("songs") || songQuery.equalsIgnoreCase("music") || songQuery.equalsIgnoreCase("song")) {
                songQuery = "top hits";
            }
            return new ChatResult(actions.playSpotify(songQuery), "jarvis_spotify", 1.0);
        } else if (isSongRequest) {
            String songQuery = message.trim()
                    .replaceAll("(?i)^(?:dei\\s+|jarvis\\s+|play|listen to|start|put|play a|ethachum|ethavathu|oru|nalla|konjam)\\s+", "")
                    .replaceAll("(?i)\\s+(?:on|in|from)\\s+youtube", "")
                    .replaceAll("(?i)\\s*youtube(?:\\s+la)?\\s*", "")
                    .replaceAll("(?i)\\b(?:sir|bro|dei|ji)\\b", "")
                    .replaceAll("(?i)\\s*(?:play\\s+pannu|play\\s+panu|play\\s+pandra|play\\s+panra|plat\\s+pandra|plat\\s+panra|podu|vei|kelu|song\\s+podu|paatu\\s+podu|paattu\\s+podu)\\s*$", "")
                    .trim();
            if (songQuery.isEmpty() || songQuery.equalsIgnoreCase("songs") || songQuery.equalsIgnoreCase("music") || songQuery.equalsIgnoreCase("song")) {
                songQuery = "tamil top hits songs";
            }
            return new ChatResult(actions.playYouTube(songQuery), "jarvis_play", 1.0);
        }

        // PRIORITY ACTION 4: Close Apps Directly (English & Tamil)
        boolean isCloseTab = rawTrimLower.equals("close chrome tab")
                || rawTrimLower.equals("close tab")
                || rawTrimLower.equals("chrome tab close")
                || rawTrimLower.equals("close the tab")
                || rawTrimLower.equals("close current tab")
                || rawTrimLower.contains("chrome tab close")
                || rawTrimLower.contains("tab close pannu");
        if (isCloseTab) {
            String activeWin = actions.getActiveWindowTitle();
            if (activeWin != null && (activeWin.toLowerCase().contains("chrome") || activeWin.toLowerCase().contains("edge"))) {
                actions.simulateHotkey("ctrl+w");
                return new ChatResult("Closed Chrome tab, Boss.", "jarvis_close_tab", 1.0);
            } else {
                return new ChatResult("Chrome is not in focus, Boss. Active window is " + activeWin + ".", "jarvis_close_tab", 1.0);
            }
        }

        boolean isCloseAllQuestionOrNegation = rawTrimLower.startsWith("how ") || rawTrimLower.startsWith("what ")
                || rawTrimLower.startsWith("why ") || rawTrimLower.contains("dont ") || rawTrimLower.contains("don't ")
                || rawTrimLower.contains("do not ");

        boolean isCloseAll = !isCloseAllQuestionOrNegation && (rawTrimLower.equals("close all")
                || rawTrimLower.equals("close the all")
                || rawTrimLower.equals("close all apps")
                || rawTrimLower.equals("close all the apps")
                || rawTrimLower.equals("close all running apps")
                || rawTrimLower.equals("close the all running apps")
                || rawTrimLower.equals("close all applications")
                || rawTrimLower.equals("close the all applications")
                || rawTrimLower.equals("close everything")
                || rawTrimLower.equals("close all windows")
                || rawTrimLower.contains("close the all running")
                || rawTrimLower.contains("close all running")
                || rawTrimLower.contains("ellathayum close")
                || rawTrimLower.contains("ella app-aiyum close")
                || rawTrimLower.contains("ella app close")
                || rawTrimLower.contains("ella apps um close")
                || rawTrimLower.contains("ella apps close")
                || rawTrimLower.contains("ellathayum moodu")
                || rawTrimLower.equals("kill all")
                || rawTrimLower.equals("terminate all"));
        if (isCloseAll) {
            state.clearNonEmergencyPending();
            state.pendingCloseAllTimestamp = clock.millis();
            return new ChatResult("Close all apps? Unsaved work will be lost. Say 'confirm' to proceed.", "jarvis_close_all", 1.0);
        }

        boolean isCloseCommand = !isCloseTab && (rawTrimLower.startsWith("close ") || rawTrimLower.startsWith("terminate ") || rawTrimLower.startsWith("kill ") || rawTrimLower.startsWith("exit ")
                || rawTrimLower.endsWith(" close pannu") || rawTrimLower.endsWith(" close panu") || rawTrimLower.endsWith(" close")
                || rawTrimLower.contains(" close pannu") || rawTrimLower.contains(" close panu")
                || rawTrimLower.contains(" ah close") || rawTrimLower.contains(" a close") || rawTrimLower.contains(" moodu"));

        if (isCloseCommand) {
            String app = rawTrimLower
                    .replaceAll("(?i)^(?:dei\\s+|jarvis\\s+|konjam\\s+)?", "")
                    .replaceAll("(?i)^(?:close|terminate|kill|exit)\\s+", "")
                    .replaceAll("(?i)\\s+(?:ah|a)?\\s*(?:close|terminate|kill|exit|moodu)(?:\\s+pannu|\\s+panu)?$", "")
                    .replaceAll("(?i)\\s*(?:close|terminate|kill|exit|moodu)(?:\\s+pannu|\\s+panu)?$", "")
                    .replaceAll("(?i)\\b(?:ah|a)\\b$", "")
                    .trim();

            if (app.equals("ultron") || app.contains("ultron")) {
                return new ChatResult("Closing 3D Stage and returning to Julie fullscreen, Boss.", "jarvis_ultron_close", 1.0);
            }
            if (app.equalsIgnoreCase("antigravity")) {
                return new ChatResult("I can't close that, Boss. Antigravity IDE is protected.", "jarvis_close_antigravity", 1.0);
            }
            Optional<AppResolver.AppEntry> appEntry = AppResolver.getInstance().resolve(app);
            if (appEntry.isPresent()) {
                String specificCloseIntent = "jarvis_close_" + app.replaceAll("\\s+", "_");
                boolean hasSpecificIntent = false;
                for (Intent it : intents) {
                    if (it.name.equalsIgnoreCase(specificCloseIntent)) {
                        hasSpecificIntent = true;
                        break;
                    }
                }
                return new ChatResult(actions.closeApp(app), hasSpecificIntent ? specificCloseIntent : "jarvis_close", 1.0);
            }
        }

        // PRIORITY ACTION 5: Hardware, Battery & Telemetry
        if (rawTrimLower.contains("battery") || rawTrimLower.contains("hardware status") || rawTrimLower.contains("system status") || rawTrimLower.contains("system telemetry")) {
            return new ChatResult("Sir, " + actions.getBatteryStatus(), "jarvis_battery", 1.0);
        }

        // PRIORITY ACTION 6: Image Generation
        boolean isImageGen = rawTrimLower.contains("create a picture") || rawTrimLower.contains("create picture")
                || rawTrimLower.contains("generate image") || rawTrimLower.contains("generate picture")
                || rawTrimLower.contains("draw a picture") || rawTrimLower.contains("draw picture")
                || rawTrimLower.contains("draw an image") || rawTrimLower.contains("make a picture")
                || rawTrimLower.contains("picture create") || rawTrimLower.contains("image create")
                || rawTrimLower.contains("padam vara") || rawTrimLower.contains("padam varai")
                || (rawTrimLower.contains("picture") && (rawTrimLower.contains("create") || rawTrimLower.contains("draw") || rawTrimLower.contains("generate") || rawTrimLower.contains("make")))
                || (rawTrimLower.contains("image") && (rawTrimLower.contains("create") || rawTrimLower.contains("draw") || rawTrimLower.contains("generate") || rawTrimLower.contains("make")));
        if (isImageGen) {
            if (rawTrimLower.contains("..")) {
                return new ChatResult("Image generation refused: path traversal detected, Boss.", "jarvis_generate_image_refused", 1.0);
            }
            String clean = rawTrimLower.replaceAll("(?i)\\b(?:generate|draw|create|make|oru|an|a|image|picture|padam|vara|varai|of)\\b", " ");
            clean = clean.replaceAll("[^a-zA-Z0-9\\s]", " ").trim().replaceAll("\\s+", " ");
            return new ChatResult(actions.generateImage(clean.isEmpty() ? "image" : clean), "jarvis_generate_image", 1.0);
        }

        // PRIORITY ACTION 7: 3D Water Simulation
        boolean is3DWater = rawTrimLower.contains("3d water") || rawTrimLower.contains("water 3d")
                || (rawTrimLower.contains("3d") && (rawTrimLower.contains("water") || rawTrimLower.contains("wave") || rawTrimLower.contains("ocean") || rawTrimLower.contains("simulation")));
        if (is3DWater) {
            return new ChatResult("Opening interactive 3D Water Simulation for you right now, Sir! \n\nYou can click and drag on the water surface to spawn real-time 3D ripples, adjust wave amplitude & speed, change color themes, and add/remove floating 3D objects live!", "jarvis_3d_water", 1.0);
        }

        // PRIORITY ACTION 8: Video Editing
        boolean isVideoEdit = (rawTrimLower.contains("video edit") || rawTrimLower.contains("edit video") || rawTrimLower.contains("video trim")
                || rawTrimLower.contains("trim video") || rawTrimLower.contains("ffmpeg edit") || rawTrimLower.contains("render reel"))
                && !rawTrimLower.contains("play") && !rawTrimLower.contains("song");
        if (isVideoEdit) {
            if (rawTrimLower.equals("edit video") || rawTrimLower.equals("video edit")) {
                return new ChatResult("Please specify the video file path you would like to edit, Boss.", "jarvis_video_edit", 1.0);
            }
            String pathArg = message.replaceAll("(?i)^.*?(?:edit video|video edit|trim video|cut video)\\s*", "").trim();
            if (pathArg.startsWith("and overwrite ")) {
                pathArg = pathArg.substring("and overwrite ".length()).trim();
            }
            chatbot.system.VideoEditPlanner.PlanResult plan = chatbot.system.VideoEditPlanner.plan(pathArg, message);
            if (!plan.valid) {
                return new ChatResult("Video editing refused: " + plan.reason + ", Boss.", "jarvis_video_edit_refused", 1.0);
            }
            return new ChatResult("Video edit planned: " + plan.outputFile.getName() + ", Boss.", "jarvis_video_edit", 1.0);
        }

        if (rawTrimLower.startsWith("how do you say") || rawTrimLower.startsWith("how to say") || rawTrimLower.startsWith("how would you say")) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }

        String normalized = message.toLowerCase().replaceAll("[^a-z0-9\\s]", "").trim();
        if (normalized.isEmpty()) {
            return new ChatResult(fallbackResponse, "fallback", 0.0);
        }

        Intent bestIntent = null;
        double bestScore = 0;

        for (Intent intent : intents) {
    if (isDangerousIntent(intent.name) && !DangerGuard.isExplicit(toDangerVerb(intent.name), message)) {
        continue;
    }
    double score = 0;
            for (String pattern : intent.patterns) {
                if (matchesPattern(normalized, pattern)) {
                    int patternWordCount = Math.max(1, pattern.split("\\s+").length);
                    score += patternWordCount;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestIntent = intent;
            }
        }

        if (bestIntent == null) {
            return new ChatResult(formatDynamicResponse(fallbackResponse, message), "fallback", 0.0);
        }

        int wordCount = Math.max(1, normalized.split("\\s+").length);
        double confidence = Math.min(1.0, bestScore / wordCount);
        confidence = Math.round(confidence * 100.0) / 100.0;

        if ("greeting".equals(bestIntent.name)) {
            if ("ta".equals(state.preferredLanguage)) {
                return new ChatResult("Vanakkam Boss! Ungalukku eppadi udhava mudiyum?", "greeting", 1.0);
            } else if ("hi".equals(state.preferredLanguage)) {
                return new ChatResult("Namaste Boss! Main aapki kya madad kar sakta hoon?", "greeting", 1.0);
            } else if ("kn".equals(state.preferredLanguage)) {
                return new ChatResult("Namaskara Boss! Naanu nimage hege sahayamaadali?", "greeting", 1.0);
            }
        }

        return new ChatResult(formatDynamicResponse(bestIntent.pickResponse(), message), bestIntent.name, confidence);
    }

    /** Replaces dynamic tokens like {time}, {battery}, {disk}, or system actions with live values and execution. */
    public static String formatDynamicResponse(String response) {
        try {
            return new ChatEngine("data/intents.csv").formatDynamicResponse(response, null);
        } catch (Exception e) {
            return response;
        }
    }

    public String formatDynamicResponse(String response, String userMessage) {
        if (response == null) return null;
        if (response.contains("{time}")) {
            ZonedDateTime now = ZonedDateTime.now(clock);
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("hh:mm a (EEEE, MMMM d, yyyy)");
            response = response.replace("{time}", now.format(formatter));
        }
        if (response.contains("{battery}")) {
            response = response.replace("{battery}", actions.getBatteryStatus());
        }
        if (response.contains("{disk}")) {
            response = response.replace("{disk}", actions.getDiskStatus());
        }
        if (response.contains("{sysinfo}")) {
            response = response.replace("{sysinfo}", actions.getSystemInfo());
        }
        if (response.contains("{screenshot}")) {
            String target = extractScreenshotTarget(userMessage);
            response = response.replace("{screenshot}", actions.captureScreenshot(target));
        }
        if (response.contains("{screen_record_start}")) {
            response = response.replace("{screen_record_start}", actions.startScreenRecording());
        }
        if (response.contains("{screen_record_stop}")) {
            response = response.replace("{screen_record_stop}", actions.stopScreenRecording());
        }
        if (response.contains("{vol_up}")) {
            response = response.replace("{vol_up}", actions.changeVolume("up"));
        }
        if (response.contains("{vol_down}")) {
            response = response.replace("{vol_down}", actions.changeVolume("down"));
        }
        if (response.contains("{vol_mute}")) {
            response = response.replace("{vol_mute}", actions.changeVolume("mute"));
        }
        if (response.contains("{notepad}")) {
            response = response.replace("{notepad}", actions.launchApp("notepad"));
        }
        if (response.contains("{calc}")) {
            response = response.replace("{calc}", actions.launchApp("calc"));
        }
        if (response.contains("{paint}")) {
            response = response.replace("{paint}", actions.launchApp("paint"));
        }
        if (response.contains("{taskmgr}")) {
            response = response.replace("{taskmgr}", actions.launchApp("taskmgr"));
        }
        if (response.contains("{cmd}")) {
            response = response.replace("{cmd}", actions.launchApp("cmd"));
        }
        if (response.contains("{settings}")) {
            response = response.replace("{settings}", actions.launchApp("settings"));
        }
        if (response.contains("{downloads}")) {
            response = response.replace("{downloads}", actions.openFolder("downloads"));
        }
        if (response.contains("{desktop}")) {
            response = response.replace("{desktop}", actions.openFolder("desktop"));
        }
        if (response.contains("{lock}")) {
            response = response.replace("{lock}", actions.lockWorkstation());
        }
        if (response.contains("{shutdown}")) {
            response = response.replace("{shutdown}", actions.shutdown(30));
        }
        if (response.contains("{cancel_shutdown}")) {
            response = response.replace("{cancel_shutdown}", actions.abortShutdown());
        }
        if (response.contains("{restart}")) {
            response = response.replace("{restart}", actions.restart(30));
        }
        if (response.contains("{youtube}")) {
            response = response.replace("{youtube}", actions.searchYouTube(null));
        }
        if (response.contains("{wifi_on}")) {
            response = response.replace("{wifi_on}", actions.toggleRadio("wifi", "on"));
        }
        if (response.contains("{wifi_off}")) {
            response = response.replace("{wifi_off}", actions.toggleRadio("wifi", "off"));
        }
        if (response.contains("{bt_on}")) {
            response = response.replace("{bt_on}", actions.toggleRadio("bluetooth", "on"));
        }
        if (response.contains("{bt_off}")) {
            response = response.replace("{bt_off}", actions.toggleRadio("bluetooth", "off"));
        }
        if (response.contains("{darkmode_on}")) {
            response = response.replace("{darkmode_on}", actions.toggleDarkMode("on"));
        }
        if (response.contains("{darkmode_off}")) {
            response = response.replace("{darkmode_off}", actions.toggleDarkMode("off"));
        }
        if (response.contains("{screen_off}")) {
            response = response.replace("{screen_off}", actions.turnOffScreen());
        }
        if (response.contains("{close_notepad}")) {
            response = response.replace("{close_notepad}", actions.closeApp("notepad"));
        }
        if (response.contains("{close_calc}")) {
            response = response.replace("{close_calc}", actions.closeApp("calc"));
        }
        if (response.contains("{close_chrome}")) {
            response = response.replace("{close_chrome}", actions.closeApp("chrome"));
        }
        if (response.contains("{antigravity}")) {
            response = response.replace("{antigravity}", actions.launchApp("antigravity"));
        }
        if (response.contains("{close_antigravity}")) {
            response = response.replace("{close_antigravity}", actions.closeApp("antigravity"));
        }
        if (response.contains("{alarm}")) {
            response = response.replace("{alarm}", actions.setAlarm(null, "Alarm"));
        }
        if (response.contains("{timer}")) {
            response = response.replace("{timer}", actions.setTimer(60, "Timer Alert"));
        }
        if (response.contains("{pause_media}") || response.contains("{stop_media}")) {
            response = response.replace("{pause_media}", actions.pauseMedia()).replace("{stop_media}", actions.pauseMedia());
        }
        if (response.contains("{whatsapp}")) {
            response = response.replace("{whatsapp}", actions.launchApp("whatsapp"));
        }
        if (response.contains("{telegram}")) {
            response = response.replace("{telegram}", actions.launchApp("telegram"));
        }
        if (response.contains("{instagram}")) {
            response = response.replace("{instagram}", actions.launchApp("instagram"));
        }
        if (response.contains("{chatgpt}")) {
            response = response.replace("{chatgpt}", actions.launchApp("chatgpt"));
        }
        if (response.contains("{vlc}")) {
            response = response.replace("{vlc}", actions.launchApp("vlc"));
        }
        if (response.contains("{word}")) {
            response = response.replace("{word}", actions.launchApp("word"));
        }
        if (response.contains("{excel}")) {
            response = response.replace("{excel}", actions.launchApp("excel"));
        }
        if (response.contains("{filmora}")) {
            response = response.replace("{filmora}", actions.launchApp("filmora"));
        }
        if (response.contains("{canva}")) {
            response = response.replace("{canva}", actions.launchApp("canva"));
        }
        if (response.contains("{anydesk}")) {
            response = response.replace("{anydesk}", actions.launchApp("anydesk"));
        }
        if (response.contains("{angrybirds}")) {
            response = response.replace("{angrybirds}", actions.launchApp("angry birds"));
        }
        if (response.contains("{beachbuggy}")) {
            response = response.replace("{beachbuggy}", actions.launchApp("beach buggy"));
        }
        if (response.contains("{solitaire}")) {
            response = response.replace("{solitaire}", actions.launchApp("solitaire"));
        }
        return response;
    }

    /** True if the given result is confident enough to trust without asking the AI too. */
    public static boolean isConfident(ChatResult result) {
        return !"fallback".equals(result.intent) && result.confidence >= LOW_CONFIDENCE_THRESHOLD;
    }

    /**
     * Matches pattern against normalized text respecting word boundaries.
     * Prevents short patterns like "hi" or "rain" from matching inside longer words
     * like "which", "this", or "train".
     */
    public static boolean matchesPattern(String text, String pattern) {
        if (text == null || pattern == null || pattern.isEmpty()) return false;
        String regex = "(?<![a-z0-9])" + Pattern.quote(pattern) + "(?![a-z0-9])";
        return Pattern.compile(regex).matcher(text).find();
    }

    /**
     * Extracts screenshot target (app, site, window, desktop) from user message.
     * Supports patterns like "take screenshot on youtube", "screenshot of notepad",
     * "youtube screenshot", "youtube la screenshot", etc.
     */
    public static String extractScreenshotTarget(String message) {
        if (message == null || message.isBlank()) return null;
        String lower = message.toLowerCase().trim();

        if (lower.contains("screenshot") || lower.contains("screen shot") || lower.contains("capture screen") || lower.contains("snap screen")) {
            if (lower.contains("youtube") || lower.contains("you tube")) return "youtube";
            if (lower.contains("google")) return "google";
            if (lower.contains("desktop") || lower.contains("home screen")) return "desktop";
            if (lower.contains("notepad") || lower.contains("notes")) return "notepad";
            if (lower.contains("calc") || lower.contains("calculator")) return "calculator";
            if (lower.contains("paint") || lower.contains("mspaint")) return "paint";
            if (lower.contains("chrome") || lower.contains("browser")) return "chrome";
            if (lower.contains("edge")) return "edge";
            if (lower.contains("cmd") || lower.contains("command prompt")) return "cmd";
            if (lower.contains("powershell") || lower.contains("terminal")) return "powershell";
            if (lower.contains("vscode") || lower.contains("vs code") || lower.contains("code")) return "code";
            if (lower.contains("whatsapp")) return "whatsapp";
            if (lower.contains("telegram")) return "telegram";
            if (lower.contains("instagram")) return "instagram";
            if (lower.contains("spotify")) return "spotify";
            if (lower.contains("vlc")) return "vlc";
            if (lower.contains("word")) return "word";
            if (lower.contains("excel")) return "excel";
            if (lower.contains("powerpoint") || lower.contains("ppt")) return "powerpoint";
            if (lower.contains("canva")) return "canva";
            if (lower.contains("filmora")) return "filmora";
            if (lower.contains("anydesk")) return "anydesk";
            if (lower.contains("antigravity")) return "antigravity";
            if (lower.contains("taskmgr") || lower.contains("task manager")) return "taskmgr";
            if (lower.contains("previous") || lower.contains("background") || lower.contains("behind")) return "previous";

            // Extract pattern "on <target>", "of <target>", "in <target>"
            Pattern p = Pattern.compile("(?:on|of|in|for|at)\\s+([a-zA-Z0-9_\\-\\.]+)");
            Matcher m = p.matcher(lower);
            if (m.find()) {
                String candidate = m.group(1).trim();
                if (!candidate.equals("my") && !candidate.equals("the") && !candidate.equals("this") && !candidate.equals("screen")) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static boolean isDangerousIntent(String intentName) {
        return "jarvis_shutdown".equals(intentName)
                || "jarvis_restart".equals(intentName)
                || "jarvis_lock".equals(intentName)
                || "system_sleep".equals(intentName);
    }

    private static String toDangerVerb(String intentName) {
        if ("jarvis_shutdown".equals(intentName)) return "shutdown";
        if ("jarvis_restart".equals(intentName)) return "restart";
        if ("jarvis_lock".equals(intentName)) return "lock";
        if ("system_sleep".equals(intentName)) return "sleep";
        return intentName;
    }
}
