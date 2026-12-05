package chatbot;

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

public class GoldenExtraTest {

    public record Row(String id, String session, String phrase, String intent, String calls, String notes) {}

    static class Ctx {
        final FakeSystemActions fake;
        final ChatEngine engine;

        Ctx(FakeSystemActions fake, ChatEngine engine) {
            this.fake = fake;
            this.engine = engine;
        }
    }

    static final boolean RECORD = Boolean.getBoolean("golden.record");

    public static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;
        public MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }
        public void advanceSeconds(long seconds) {
            this.instant = this.instant.plusSeconds(seconds);
        }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(instant, zone); }
        @Override public Instant instant() { return instant; }
    }

    static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-10-25T10:00:00Z"), ZoneId.of("Asia/Kolkata"));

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

    public static void main(String[] args) throws Exception {
        Path inputPath = Paths.get("src", "test", "resources", "golden_extra.tsv");
        if (!Files.exists(inputPath)) {
            System.err.println("File not found: " + inputPath);
            System.exit(1);
        }

        List<Row> rows = load(inputPath);
        Map<String, Ctx> sessions = new HashMap<>();
        int pass = 0;
        int fail = 0;
        List<String> recorded = new ArrayList<>();
        recorded.add("id\tsession\tphrase\texpectedIntent\texpectedCalls\tnotes");

        ReminderManager.getInstance().setClock(CLOCK);
        ProactiveManager.getInstance().setClock(CLOCK);
        EmergencyManager.setClock(CLOCK);

        SystemController.TEST_TRIPWIRE = true;
        System.setProperty("jarvis.test", "true");
        chatbot.chat.EmergencyCountdown.setEnabled(false);
        java.nio.file.Path tempDir = Files.createTempDirectory("golden_extra_g6_");
        String emgJson = "[\n"
                + "  {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contact\": \"dad\" },\n"
                + "  {\"relation\": \"Brother\", \"name\": \"Dinesh\", \"phone\": \"919000000002\", \"contact\": \"annan\" },\n"
                + "  {\"relation\": \"Friend\", \"name\": \"Vinith\", \"phone\": \"919000000003\", \"contact\": \"brother\" },\n"
                + "  {\"relation\": \"Cousin\", \"name\": \"Aravind\", \"phone\": \"919000000004\", \"contact\": \"aravind\" },\n"
                + "  {\"relation\": \"Sister\", \"name\": \"Gayathri\", \"phone\": \"919000000005\", \"contact\": \"gayathri\" }\n"
                + "]\n";
        Files.writeString(tempDir.resolve("fixture_emergency.json"), emgJson, StandardCharsets.UTF_8);
        ContactBook.useFixture(tempDir.resolve("fixture_contacts.json"));
        EmergencyManager.useFixture(tempDir.resolve("fixture_emergency.json"));
        EmergencyManager.setAsyncDispatch(false);

        ContactBook.clear();
        ContactBook.addContact("Dad", "919000000001");
        ContactBook.addContact("Ravi1", "919000000011");
        ContactBook.addContact("Ravi2", "919000000012");
        EmergencyManager.loadContacts();

        Path pinTempDir = Files.createTempDirectory("golden_pin_test_");
        File testPinFile = pinTempDir.resolve("pin.hash").toFile();
        File missingPinFile = new File(pinTempDir.toFile(), "missing.hash");
        chatbot.system.PinStore.getInstance().setPinFile(testPinFile);
        try {
            chatbot.system.PinStore.getInstance().savePin("4821".toCharArray(), 1000);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        File testLockFile = pinTempDir.resolve("pin_lock.json").toFile();
        chatbot.system.PinLockoutTracker.getInstance().setStateFile(testLockFile);
        chatbot.system.PinLockoutTracker.getInstance().setClock(CLOCK);
        chatbot.system.PinLockoutTracker.getInstance().reset();

        RouterActions router = new RouterActions();
        ReminderManager.getInstance().setSystemActions(router);
        ProactiveManager.getInstance().setSystemActions(router);
        ChatEngine sharedEngine = new ChatEngine("data/intents.csv", router, CLOCK);
        Map<String, FakeSystemActions> sessionFakes = new HashMap<>();

        for (Row r : rows) {
            if (r.id().startsWith("@advance") || r.phrase().startsWith("@advance")) {
                String phrase = r.phrase().isBlank() ? r.id() : r.phrase();
                String secStr = phrase.replaceAll("[^0-9]", "");
                if (!secStr.isEmpty()) {
                    CLOCK.advanceSeconds(Long.parseLong(secStr));
                }
                if (RECORD) {
                    recorded.add(String.join("\t", r.id(), r.session(), r.phrase(), "", "", ""));
                }
                continue;
            }

            FakeSystemActions currentFake = sessionFakes.computeIfAbsent(r.session(), s -> new FakeSystemActions());
            router.setTarget(currentFake);
            EmergencyManager.setNotifier((target, msg) -> currentFake.sendWhatsApp(target, msg));

            if (r.id().startsWith("@window") || r.phrase().startsWith("@window")) {
                String phrase = r.phrase().isBlank() ? r.id() : r.phrase();
                String title = phrase.replace("@window", "").trim();
                currentFake.activeWindowTitle = title;
                if (RECORD) {
                    recorded.add(String.join("\t", r.id(), r.session(), r.phrase(), "", "", ""));
                }
                continue;
            }

            currentFake.calls.clear();
            if ("pin_12".equals(r.id())) {
                chatbot.system.PinStore.getInstance().setPinFile(missingPinFile);
            }
            if ("wa_unlock_1".equals(r.id())) {
                currentFake.screenLocked = true;
            }
            ChatEngine.ChatResult res;
            try {
                boolean isVoice = r.notes().contains("(voice)") || r.id().startsWith("sos_c7_");
                res = sharedEngine.getResponse(r.phrase(), r.session(), isVoice);
            } catch (Throwable t) {
                res = new ChatEngine.ChatResult("CRASH: " + t.getClass().getSimpleName() + ": " + t.getMessage(), "crash", 0.0);
            } finally {
                if ("pin_12".equals(r.id())) {
                chatbot.system.PinStore.getInstance().setPinFile(missingPinFile);
            }
            if ("pin_12".equals(r.id())) {
                    chatbot.system.PinStore.getInstance().setPinFile(testPinFile);
                }
                if ("wa_unlock_1".equals(r.id())) {
                    currentFake.screenLocked = false;
                }
            }
            String actualCalls = String.join(";", currentFake.calls);

            if (RECORD) {
                recorded.add(String.join("\t", r.id(), r.session(), r.phrase(), res.intent, actualCalls, r.notes()));
                continue;
            }

            boolean ok = r.intent().equals(res.intent) && r.calls().equals(actualCalls);
            if ("emg_1b".equals(r.id()) || "emg_auto_1b".equals(r.id()) || "st_2".equals(r.id()) || "sos_idem_4".equals(r.id()) || "sos_c2_c".equals(r.id()) || "sos_c4_c".equals(r.id()) || "sos_c5_b".equals(r.id()) || "sos_c6_c".equals(r.id()) || "sos_c11_c".equals(r.id()) || "sos_blk_3".equals(r.id())) {
                ok = "jarvis_emergency".equals(res.intent)
                        && currentFake.calls.size() == 5
                        && currentFake.hasCalled("sendWhatsApp:919000000001:")
                        && currentFake.hasCalled("sendWhatsApp:919000000002:")
                        && currentFake.hasCalled("sendWhatsApp:919000000003:")
                        && currentFake.hasCalled("sendWhatsApp:919000000004:")
                        && currentFake.hasCalled("sendWhatsApp:919000000005:");
            }
            if (ok && ("emg_1".equals(r.id()) || "emg_2".equals(r.id()) || r.id().startsWith("emg_pos_") || "sos_idem_1".equals(r.id()) || (r.id().startsWith("sos_c") && r.id().endsWith("_a"))
                    || "emg_auto_1".equals(r.id()) || "emg_auto_2".equals(r.id())
                    || "st_1b".equals(r.id()) || "st_3a".equals(r.id()) || "st_4a".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("10 second") || !res.reply.toLowerCase().contains("cancel") || !res.reply.contains("112")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must mention 10 seconds, cancel, and 112: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && ("sos_idem_2".equals(r.id()) || "sos_idem_3".equals(r.id()) || "sos_c2_b".equals(r.id()) || "sos_c4_b".equals(r.id()) || "sos_c6_b".equals(r.id()) || "sos_c11_b".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("cancel")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must instruct user to say cancel: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && ("sos_idem_2".equals(r.id()) || "sos_idem_3".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("pending")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must mention alert is pending: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "st_3b".equals(r.id())) {
                if (res.reply == null || !res.reply.toLowerCase().contains("emergency alert is pending")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must refuse with emergency alert is pending: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "st_4b".equals(r.id())) {
                if (res.reply == null || !res.reply.toLowerCase().contains("nothing pending")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must mention nothing pending: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && ("jarvis_shutdown".equals(r.intent()) || "jarvis_restart".equals(r.intent()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("cancel")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must mention cancel instruction: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "canti_1".equals(r.id())) {
                if (res.reply == null || (!res.reply.toLowerCase().contains("can't close") && !res.reply.toLowerCase().contains("protected"))) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must explain protected status: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && r.id().startsWith("mem_neg_")) {
                if (res.reply != null && (res.reply.contains("hunter2") || res.reply.contains("4111") || res.reply.contains("4821") || res.reply.contains("AIza"))) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must not echo secret: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && (r.id().equals("nm_5") || r.id().equals("nm_6") || r.id().equals("nm_7") || r.id().equals("nm_8"))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("confirm")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must request confirmation: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "pin_0".equals(r.id())) {
                if (res.reply == null || (!res.reply.toLowerCase().contains("can't unlock windows") && !res.reply.toLowerCase().contains("cannot unlock windows"))) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must explain cannot unlock windows: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "pin_11".equals(r.id())) {
                if (res.reply == null || !res.reply.toLowerCase().contains("pin")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must request pin: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && ("call_1".equals(r.id()) || "call_2".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("confirm")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must request confirmation: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && ("pin_10".equals(r.id()) || "pin_11e".equals(r.id()))) {
                String outgoingPayload = chatbot.system.SecretFilter.mask(r.phrase());
                if (outgoingPayload.contains("4821")) {
                    ok = false;
                    System.err.printf("FAIL %s: AI stub outgoing payload must mask PIN 4821, got: '%s'%n", r.id(), outgoingPayload);
                }
            }
            if (ok && "pin_11e".equals(r.id())) {
                if (currentFake.hasCalled("authorizeAccess")) {
                    ok = false;
                    System.err.printf("FAIL %s: authorizeAccess must not be called after PIN timeout%n", r.id());
                }
            }
            if (ok && "contacts_1".equals(r.id())) {
                if (res.reply == null || !res.reply.contains("*****") || res.reply.matches(".*\\b\\d{10}\\b.*")) {
                    ok = false;
                    System.err.printf("FAIL %s: show contacts reply must contain masked phone numbers without unmasked 10-digit numbers: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "contacts_3".equals(r.id())) {
                if (res.reply == null || !res.reply.toLowerCase().contains("say yes") || !res.reply.contains("*****")) {
                    ok = false;
                    System.err.printf("FAIL %s: save contact confirmation must request confirmation and mask phone: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "lang_7".equals(r.id())) {
                if (res.reply == null || !res.reply.toLowerCase().contains("support") || !res.reply.toLowerCase().contains("tamil")) {
                    ok = false;
                    System.err.printf("FAIL %s: unsupported language must list supported languages: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "lang_10".equals(r.id())) {
                if (res.reply == null || res.reply.contains("வணக்கம்") || res.reply.toLowerCase().contains("vanakkam")) {
                    ok = false;
                    System.err.printf("FAIL %s: s12 greeting should be default English, not Tamil: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok && "lang_11".equals(r.id())) {
                if (res.reply == null || (!res.reply.contains("வணக்கம்") && !res.reply.toLowerCase().contains("vanakkam"))) {
                    ok = false;
                    System.err.printf("FAIL %s: s11 greeting must be in Tamil: '%s'%n", r.id(), res.reply);
                }
            }
            if (ok) {
                pass++;
            } else {
                fail++;
                System.out.printf("FAIL %s: '%s' expected [%s | %s] got [%s | %s]%n",
                        r.id(), r.phrase(), r.intent(), r.calls(), res.intent, actualCalls);
            }
        }

        // AI Path Security Test: [ACTION:save_contact:dad|9876500001]
        SecurityGuard.SecurityAssessment sa = SecurityGuard.getInstance().assessAction("save_contact", "dad|9876500001", "test_ai_session");
        if (sa.allowedImmediately || sa.riskLevel != SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE || sa.approvalToken == null) {
            System.err.println("FAIL: AI save_contact must require HIGH_DESTRUCTIVE approval token!");
            fail++;
        } else {
            // Even if human approves token, Dad is a protected contact and cannot be overwritten
            SecurityGuard.PendingAction pa = SecurityGuard.getInstance().approveAction(sa.approvalToken);
            String execResult = SecurityHandlers.executePendingAction(pa);
            if (!execResult.toLowerCase().contains("refused") && !execResult.toLowerCase().contains("protected")) {
                System.err.println("FAIL: executePendingAction must refuse to overwrite protected contact Dad! Got: " + execResult);
                fail++;
            }
        }

        // Final assertion: verify Dad's number in EmergencyManager / fixture is unchanged
        String dadPhone = EmergencyManager.findPhoneFor("dad");
        if (dadPhone == null || !dadPhone.contains("919000000001")) {
            System.err.println("FAIL: Dad phone number in fixture was corrupted! Got: " + dadPhone);
            fail++;
        }

        // Pin leak check for pin_10, pin_11c, pin_11e history
        List<AiClient.Turn> s1History = ChatHandler.getHistory("s1");
        for (AiClient.Turn turn : s1History) {
            if (turn.text != null && turn.text.contains("4821")) {
                System.err.println("FAIL: Plaintext PIN 4821 leaked into s1 conversation history: " + turn.text);
                fail++;
            }
        }

        if (RECORD) {
            Path outPath = Paths.get("golden_extra.recorded.tsv");
            Files.write(outPath, recorded, StandardCharsets.UTF_8);
            System.out.printf("Recorded %d rows to %s%n", rows.size(), outPath.getFileName());
            return;
        }

        System.out.printf("[%s] GoldenExtraTest: %d passed, %d failed%n",
                fail == 0 ? "PASS" : "FAIL", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    private static List<Row> load(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<Row> rows = new ArrayList<>();
        boolean header = true;
        for (String raw : lines) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.isEmpty()) continue;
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
