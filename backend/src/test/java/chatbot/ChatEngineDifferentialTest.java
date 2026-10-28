package chatbot;

import chatbot.chat.ConversationState;

import chatbot.ContactBook;
import chatbot.EmergencyManager;
import chatbot.MemoryVault;
import chatbot.ReminderManager;
import chatbot.SecurityGuard;
import chatbot.system.PinLockoutTracker;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.*;

public class ChatEngineDifferentialTest {

    public record Row(String id, String session, String phrase, String intent, String calls, String notes) {}

    public static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;
        public MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }
        public void advanceSeconds(long s) { this.instant = this.instant.plusSeconds(s); }
        public void setInstant(Instant i) { this.instant = i; }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(instant, zone); }
        @Override public Instant instant() { return instant; }
    }

    private static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-10-26T10:00:00Z"), ZoneId.of("Asia/Kolkata"));

    static class RouterActions implements chatbot.system.SystemActions {
        FakeSystemActions target;
        public void setTarget(FakeSystemActions target) { this.target = target; }
        @Override public boolean isScreenLocked() { return target != null && target.isScreenLocked(); }
        @Override public String shutdown(int seconds) { return target != null ? target.shutdown(seconds) : ""; }
        @Override public String abortShutdown() { return target != null ? target.abortShutdown() : ""; }
        @Override public String restart(int seconds) { return target != null ? target.restart(seconds) : ""; }
        @Override public String lockWorkstation() { return target != null ? target.lockWorkstation() : ""; }
        @Override public String handleUnlockRequest(String pin) { return target != null ? target.handleUnlockRequest(pin) : ""; }
        @Override public String sleepSystem() { return target != null ? target.sleepSystem() : ""; }
        @Override public String turnOffScreen() { return target != null ? target.turnOffScreen() : ""; }
        @Override public String wakeScreen() { return target != null ? target.wakeScreen() : ""; }
        @Override public String toggleDarkMode(String state) { return target != null ? target.toggleDarkMode(state) : ""; }
        @Override public String toggleRadio(String radio, String state) { return target != null ? target.toggleRadio(radio, state) : ""; }
        @Override public String changeVolume(String level) { return target != null ? target.changeVolume(level) : ""; }
        @Override public String pauseMedia() { return target != null ? target.pauseMedia() : ""; }
        @Override public boolean stopSpeaking() { return target != null && target.stopSpeaking(); }
        @Override public String speak(String text) { return target != null ? target.speak(text) : ""; }
        @Override public String launchApp(String appName) { return target != null ? target.launchApp(appName) : ""; }
        @Override public String closeApp(String appName) { return target != null ? target.closeApp(appName) : ""; }
        @Override public String closeAllApps() { return target != null ? target.closeAllApps() : ""; }
        @Override public String openFolder(String folderName) { return target != null ? target.openFolder(folderName) : ""; }
        @Override public String openUrl(String url) { return target != null ? target.openUrl(url) : ""; }
        @Override public String searchGoogle(String query) { return target != null ? target.searchGoogle(query) : ""; }
        @Override public String searchYouTube(String query) { return target != null ? target.searchYouTube(query) : ""; }
        @Override public String playYouTube(String query) { return target != null ? target.playYouTube(query) : ""; }
        @Override public String playSpotify(String query) { return target != null ? target.playSpotify(query) : ""; }
        @Override public String captureScreenshot(String targetParam) { return target != null ? target.captureScreenshot(targetParam) : ""; }
        @Override public boolean isScreenRecording() { return target != null && target.isScreenRecording(); }
        @Override public String startScreenRecording() { return target != null ? target.startScreenRecording() : ""; }
        @Override public String stopScreenRecording() { return target != null ? target.stopScreenRecording() : ""; }
        @Override public String simulateHotkey(String combo) { return target != null ? target.simulateHotkey(combo) : ""; }
        @Override public String setTimer(int seconds, String reason) { return target != null ? target.setTimer(seconds, reason) : ""; }
        @Override public String cancelTimer() { return target != null ? target.cancelTimer() : ""; }
        @Override public String setAlarm(String timeStr, String label) { return target != null ? target.setAlarm(timeStr, label) : ""; }
        @Override public String cancelAlarm() { return target != null ? target.cancelAlarm() : ""; }
        @Override public String cancelReminder() { return target != null ? target.cancelReminder() : ""; }
        @Override public String sendWhatsApp(String targetParam, String message) { return target != null ? target.sendWhatsApp(targetParam, message) : ""; }
        @Override public String getBatteryStatus() { return target != null ? target.getBatteryStatus() : ""; }
        @Override public String getDiskStatus() { return target != null ? target.getDiskStatus() : ""; }
        @Override public String getSystemInfo() { return target != null ? target.getSystemInfo() : ""; }
        @Override public String checkSystemUsageStatus() { return target != null ? target.checkSystemUsageStatus() : ""; }
        @Override public String getActiveWindowTitle() { return target != null ? target.getActiveWindowTitle() : ""; }
        @Override public String getOpenAppsSummary() { return target != null ? target.getOpenAppsSummary() : ""; }
        @Override public String getClipboardText() { return target != null ? target.getClipboardText() : ""; }
        @Override public String analyzeClipboard() { return target != null ? target.analyzeClipboard() : ""; }
        @Override public String getCurrentContextSummary() { return target != null ? target.getCurrentContextSummary() : ""; }
        @Override public String authorizeAccess() { return target != null ? target.authorizeAccess() : ""; }
        @Override public String resumeSurveillance() { return target != null ? target.resumeSurveillance() : ""; }
        @Override public String generateImage(String prompt) { return target != null ? target.generateImage(prompt) : ""; }
        @Override public String executeVideoEdit(String prompt) { return target != null ? target.executeVideoEdit(prompt) : ""; }
    }

    private static void resetAll(Path tempDir, String prefix, FakeSystemActions fake, ConversationState convState) throws Exception {
        CLOCK.setInstant(Instant.parse("2026-10-26T10:00:00Z"));

        if (convState != null) {
            for (var entry : convState.getSessionStates().entrySet()) {
                var s = entry.getValue();
                if (s.pendingEmergency != null && s.pendingEmergency.autoFireFuture != null) {
                    s.pendingEmergency.autoFireFuture.cancel(false);
                }
            }
            convState.clearAllSessions();
        }

        if (fake != null) {
            fake.calls.clear();
            fake.recording = false;
            fake.screenLocked = false;
            fake.activeWindowTitle = "Code - Visual Studio Code";
        }

        ReminderManager.getInstance().cancelAll();
        ReminderManager.getInstance().setClock(CLOCK);
        ReminderManager.getInstance().setSystemActions(fake);

        ProactiveManager.getInstance().setClock(CLOCK);
        ProactiveManager.getInstance().setSystemActions(fake);

        Path vaultFile = tempDir.resolve("vault_" + prefix + ".enc");
        MemoryVault.getInstance().setVaultFile(vaultFile.toFile());
        MemoryVault.getInstance().clear();

        Path contactsFile = tempDir.resolve("contacts_" + prefix + ".json");
        Path emgFile = tempDir.resolve("emergency_" + prefix + ".json");

        String emgJson = """
        [
          {"relation": "Dad", "name": "Dad", "phone": "919000000001", "contact": "dad" },
          {"relation": "Brother", "name": "Dinesh", "phone": "919000000002", "contact": "annan" },
          {"relation": "Friend", "name": "Vinith", "phone": "919000000003", "contact": "brother" },
          {"relation": "Cousin", "name": "Aravind", "phone": "919000000004", "contact": "aravind" },
          {"relation": "Sister", "name": "Gayathri", "phone": "919000000005", "contact": "gayathri" }
        ]
        """;
        Files.writeString(emgFile, emgJson, StandardCharsets.UTF_8);

        ContactBook.useFixture(contactsFile);
        ContactBook.clear();
        ContactBook.addContact("Dad", "919000000001");
        ContactBook.addContact("Dinesh", "919000000002");
        ContactBook.addContact("Vinith", "919000000003");
        ContactBook.addContact("Ravi1", "919000000011");
        ContactBook.addContact("Ravi2", "919000000012");
        ContactBook.save();

        EmergencyManager.useFixture(emgFile);
        EmergencyManager.setAsyncDispatch(false);
        EmergencyManager.setClock(CLOCK);

        File testPinFile = tempDir.resolve("pin_" + prefix + ".hash").toFile();
        chatbot.system.PinStore.getInstance().setPinFile(testPinFile);
        try {
            chatbot.system.PinStore.getInstance().savePin("4821".toCharArray(), 1000);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        File lockFile = tempDir.resolve("lockout_" + prefix + ".json").toFile();
        PinLockoutTracker.getInstance().setStateFile(lockFile);
        PinLockoutTracker.getInstance().reset();
        PinLockoutTracker.getInstance().setClock(CLOCK);

        SecurityGuard.getInstance().resetForTest();
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Running ChatEngineDifferentialTest (Legacy vs Handler Pipeline)...");
        int passed = 0;
        int failed = 0;

        SystemController.TEST_TRIPWIRE = true;
        chatbot.chat.EmergencyCountdown.setEnabled(false);
        try {
            Path tempDir = Files.createTempDirectory("differential_test_");
        RouterActions router = new RouterActions();
        FakeSystemActions fake = new FakeSystemActions();
        router.setTarget(fake);
        LegacyChatEngineOracle oracle = new LegacyChatEngineOracle("data/intents.csv", router, CLOCK);
        ChatEngine engine = new ChatEngine("data/intents.csv", router, CLOCK);

        // 1. Single Phrase Variants from data/intents.csv
        List<String> variants = loadIntentCsvVariants("data/intents.csv");
        System.out.println("Testing " + variants.size() + " single-phrase variants from data/intents.csv...");

        int varIdx = 0;
        for (String phrase : variants) {
            varIdx++;
            resetAll(tempDir, "var_leg_" + varIdx, fake, oracle.getConversationState());
            EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
            ChatEngine.ChatResult resLegacy = oracle.getResponse(phrase, "diff_var", false);
            List<String> callsLegacy = new ArrayList<>(fake.calls);

            resetAll(tempDir, "var_fresh_" + varIdx, fake, engine.getConversationState());
            EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
            ChatEngine.ChatResult resFresh = engine.getResponse(phrase, "diff_var", false);
            List<String> callsFresh = new ArrayList<>(fake.calls);

            boolean match = resLegacy.intent.equals(resFresh.intent)
                    && resLegacy.confidence == resFresh.confidence
                    && callsLegacy.equals(callsFresh);

            if (match) {
                passed++;
            } else {
                failed++;
                System.err.printf("[FAIL] Variant '%s': legacy[intent=%s, calls=%s] vs fresh[intent=%s, calls=%s]%n",
                        phrase, resLegacy.intent, callsLegacy, resFresh.intent, callsFresh);
            }
        }

        // 2. Multi-turn Session Corpus from golden_extra.tsv
        List<Row> rows = loadGoldenTsv("src/test/resources/golden_extra.tsv");
        Map<String, List<Row>> sessions = new LinkedHashMap<>();
        for (Row r : rows) {
            sessions.computeIfAbsent(r.session(), k -> new ArrayList<>()).add(r);
        }
        System.out.println("Testing " + sessions.size() + " multi-turn sessions (" + rows.size() + " rows) from golden_extra.tsv...");

        for (Map.Entry<String, List<Row>> entry : sessions.entrySet()) {
            String sid = entry.getKey();
            List<Row> sessionRows = entry.getValue();

            // Run on legacy
            resetAll(tempDir, "ses_leg_" + sid, fake, oracle.getConversationState());
            EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
            List<ChatEngine.ChatResult> legacyResults = new ArrayList<>();
            List<List<String>> legacyCalls = new ArrayList<>();
            for (Row r : sessionRows) {
                if (r.id().startsWith("@advance") || r.phrase().startsWith("@advance")) {
                    String p = r.phrase().isBlank() ? r.id() : r.phrase();
                    String sec = p.replaceAll("[^0-9]", "");
                    if (!sec.isEmpty()) CLOCK.advanceSeconds(Long.parseLong(sec));
                    continue;
                }
                if (r.id().startsWith("@window") || r.phrase().startsWith("@window")) {
                    String p = r.phrase().isBlank() ? r.id() : r.phrase();
                    fake.activeWindowTitle = p.replace("@window", "").trim();
                    continue;
                }
                fake.calls.clear();
                ChatEngine.ChatResult res = oracle.getResponse(r.phrase(), sid, false);
                legacyResults.add(res);
                legacyCalls.add(new ArrayList<>(fake.calls));
            }
            Map<String, String> legacyVault = new HashMap<>(MemoryVault.getInstance().getAllMemories());
            List<ContactBook.ContactEntry> legacyContacts = new ArrayList<>(ContactBook.getAllContacts());

            // Run on fresh pipeline
            resetAll(tempDir, "ses_fresh_" + sid, fake, engine.getConversationState());
            EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
            List<ChatEngine.ChatResult> freshResults = new ArrayList<>();
            List<List<String>> freshCalls = new ArrayList<>();
            for (Row r : sessionRows) {
                if (r.id().startsWith("@advance") || r.phrase().startsWith("@advance")) {
                    String p = r.phrase().isBlank() ? r.id() : r.phrase();
                    String sec = p.replaceAll("[^0-9]", "");
                    if (!sec.isEmpty()) CLOCK.advanceSeconds(Long.parseLong(sec));
                    continue;
                }
                if (r.id().startsWith("@window") || r.phrase().startsWith("@window")) {
                    String p = r.phrase().isBlank() ? r.id() : r.phrase();
                    fake.activeWindowTitle = p.replace("@window", "").trim();
                    continue;
                }
                fake.calls.clear();
                ChatEngine.ChatResult res = engine.getResponse(r.phrase(), sid, false);
                freshResults.add(res);
                freshCalls.add(new ArrayList<>(fake.calls));
            }
            Map<String, String> freshVault = new HashMap<>(MemoryVault.getInstance().getAllMemories());
            List<ContactBook.ContactEntry> freshContacts = new ArrayList<>(ContactBook.getAllContacts());

            boolean sessionMatch = true;
            if (legacyResults.size() != freshResults.size()) {
                sessionMatch = false;
                System.err.printf("[FAIL-SIZE] Session '%s': legacy size %d != fresh size %d%n", sid, legacyResults.size(), freshResults.size());
            } else {
                for (int i = 0; i < legacyResults.size(); i++) {
                    ChatEngine.ChatResult leg = legacyResults.get(i);
                    ChatEngine.ChatResult fresh = freshResults.get(i);
                    List<String> legC = legacyCalls.get(i);
                    List<String> freshC = freshCalls.get(i);

                    boolean intentMatch = leg.intent.equals(fresh.intent);
                    boolean callsMatch = legC.equals(freshC);
                    boolean replyMatch = leg.reply.equals(fresh.reply);
                    if (!replyMatch && Set.of("greeting", "goodbye", "thanks", "joke", "mood", "capabilities").contains(leg.intent)) {
                        replyMatch = !leg.reply.isBlank() && !fresh.reply.isBlank();
                    }

                    if (!intentMatch || !callsMatch || !replyMatch) {
                        sessionMatch = false;
                        System.err.printf("[FAIL-STEP] Session '%s' step %d (phrase='%s'): intentMatch=%b (leg=%s, fresh=%s), callsMatch=%b (leg=%s, fresh=%s), replyMatch=%b%n",
                                sid, i, sessionRows.get(i).phrase(), intentMatch, leg.intent, fresh.intent, callsMatch, legC, freshC, replyMatch);
                        break;
                    }
                }
            }

            if (!legacyVault.equals(freshVault)) {
                sessionMatch = false;
                System.err.printf("[FAIL-VAULT] Session '%s': legacy vault != fresh vault%n", sid);
            }
            if (!contactsEqual(legacyContacts, freshContacts)) {
                sessionMatch = false;
                System.err.printf("[FAIL-CONTACTS] Session '%s': legacy contacts (%d) != fresh contacts (%d)%n", sid, legacyContacts.size(), freshContacts.size());
            }

            if (sessionMatch) {
                passed++;
            } else {
                failed++;
                System.err.printf("[FAIL] Session '%s' differential mismatch!%n", sid);
            }
        }

        // 3. Edge Cases: null, blank, whitespace, 5000-char input, voice origin
        String[] edgeCases = new String[] {
            null,
            "",
            "   ",
            "\t\n\r",
            "what is ".repeat(600), // ~4800 chars
            "4821",
            "authorize access",
            "unlock screen"
        };
        boolean[] voiceOrigins = new boolean[] { false, true };

        System.out.println("Testing edge cases and voice origins...");
        int edgeIdx = 0;
        for (String edge : edgeCases) {
            for (boolean voice : voiceOrigins) {
                edgeIdx++;
                resetAll(tempDir, "edge_leg_" + edgeIdx, fake, oracle.getConversationState());
                ChatEngine.ChatResult resLeg = oracle.getResponse(edge, "diff_edge", voice);
                List<String> callsLeg = new ArrayList<>(fake.calls);

                resetAll(tempDir, "edge_fresh_" + edgeIdx, fake, engine.getConversationState());
                ChatEngine.ChatResult resFresh = engine.getResponse(edge, "diff_edge", voice);
                List<String> callsFresh = new ArrayList<>(fake.calls);

                boolean replyMatch = resLeg.reply.equals(resFresh.reply);
                if (!replyMatch && Set.of("greeting", "goodbye", "thanks", "joke", "mood", "capabilities").contains(resLeg.intent)) {
                    replyMatch = !resLeg.reply.isBlank() && !resFresh.reply.isBlank();
                }

                boolean match = resLeg.intent.equals(resFresh.intent)
                        && replyMatch
                        && callsLeg.equals(callsFresh);

                if (match) {
                    passed++;
                } else {
                    failed++;
                    System.err.printf("[FAIL] Edge case '%s' (voice=%b): legacy=%s vs fresh=%s%n",
                            edge, voice, resLeg.intent, resFresh.intent);
                }
            }
        }

        // 4. Pending State x Follow-up Matrix (12 setups x 11 follow-ups = 132 combinations)
        String[] setups = new String[] {
            "message dad",
            "message ravi",
            "send whatsapp to dad hi",
            "my name is Ravi",
            "forget everything",
            "save contact tester 9876500000",
            "remove contact tester",
            "timer",
            "authorize access",
            "close all apps",
            "sos",
            null
        };

        String[] followUps = new String[] {
            "yes",
            "confirm",
            "cancel",
            "reject",
            "no",
            "stop",
            "1",
            "2",
            "hello",
            "4821",
            ""
        };

        System.out.println("Testing Pending State x Follow-up Matrix (12 x 11 = 132 combinations)...");
        int matIdx = 0;
        for (String setup : setups) {
            for (String followUp : followUps) {
                matIdx++;
                String sid = "mat_" + matIdx;

                // Legacy
                resetAll(tempDir, "mat_leg_" + matIdx, fake, oracle.getConversationState());
                EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
                if ("remove contact tester".equals(setup)) {
                    ContactBook.addContact("tester", "9876500000");
                    ContactBook.save();
                } else if ("save contact tester 9876500000".equals(setup)) {
                    ContactBook.removeContact("tester");
                    ContactBook.save();
                }
                if (setup != null) {
                    oracle.getResponse(setup, sid, false);
                }
                fake.calls.clear();
                ChatEngine.ChatResult resLeg = oracle.getResponse(followUp, sid, false);
                List<String> callsLeg = new ArrayList<>(fake.calls);

                // Fresh Pipeline
                resetAll(tempDir, "mat_fresh_" + matIdx, fake, engine.getConversationState());
                EmergencyManager.setNotifier((target, msg) -> fake.sendWhatsApp(target, msg));
                if ("remove contact tester".equals(setup)) {
                    ContactBook.addContact("tester", "9876500000");
                    ContactBook.save();
                } else if ("save contact tester 9876500000".equals(setup)) {
                    ContactBook.removeContact("tester");
                    ContactBook.save();
                }
                if (setup != null) {
                    engine.getResponse(setup, sid, false);
                }
                fake.calls.clear();
                ChatEngine.ChatResult resFresh = engine.getResponse(followUp, sid, false);
                List<String> callsFresh = new ArrayList<>(fake.calls);

                boolean replyMatch = resLeg.reply.equals(resFresh.reply);
                if (!replyMatch && Set.of("greeting", "goodbye", "thanks", "joke", "mood", "capabilities").contains(resLeg.intent)) {
                    replyMatch = !resLeg.reply.isBlank() && !resFresh.reply.isBlank();
                }

                boolean match = resLeg.intent.equals(resFresh.intent)
                        && replyMatch
                        && callsLeg.equals(callsFresh);

                if (match) {
                    passed++;
                } else {
                    failed++;
                    System.err.printf("[FAIL-MATRIX] setup='%s', followUp='%s': legacy[intent=%s, reply='%s', calls=%s] vs fresh[intent=%s, reply='%s', calls=%s]%n",
                            setup, followUp, resLeg.intent, resLeg.reply, callsLeg, resFresh.intent, resFresh.reply, callsFresh);
                }
            }
        }

            System.out.printf("ChatEngineDifferentialTest: %d passed, %d failed%n", passed, failed);
            if (failed > 0) {
                System.exit(1);
            }
        } finally {
            chatbot.chat.EmergencyCountdown.setEnabled(true);
        }
    }

    private static List<String> loadIntentCsvVariants(String path) throws IOException {
        List<String> variants = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split(",", -1);
            if (parts.length >= 2) {
                String[] pats = parts[1].split("\\|");
                for (String p : pats) {
                    String pt = p.trim();
                    if (!pt.isEmpty()) {
                        variants.add(pt);
                    }
                }
            }
        }
        return variants;
    }

    private static boolean contactsEqual(List<ContactBook.ContactEntry> a, List<ContactBook.ContactEntry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!Objects.equals(a.get(i).name, b.get(i).name)
                    || !Objects.equals(a.get(i).phone, b.get(i).phone)) {
                return false;
            }
        }
        return true;
    }

    private static List<Row> loadGoldenTsv(String path) throws IOException {
        List<Row> rows = new ArrayList<>();
        List<String> lines = Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8);
        boolean header = true;
        for (String raw : lines) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (header) {
                header = false;
                continue;
            }
            String[] parts = raw.replace("\uFEFF", "").split("\t", -1);
            String id = parts.length > 0 ? parts[0].trim() : "";
            String session = parts.length > 1 ? parts[1].trim() : "";
            String phrase = parts.length > 2 ? parts[2].trim() : "";
            String intent = parts.length > 3 ? parts[3].trim() : "";
            String calls = parts.length > 4 ? parts[4].trim() : "";
            String notes = parts.length > 5 ? parts[5].trim() : "";
            rows.add(new Row(id, session, phrase, intent, calls, notes));
        }
        return rows;
    }
}
