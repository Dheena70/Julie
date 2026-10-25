package chatbot;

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

        System.setProperty("jarvis.test", "true");
        java.nio.file.Path tempDir = Files.createTempDirectory("golden_extra_g6_");
        ContactBook.useFixture(tempDir.resolve("fixture_contacts.json"));
        EmergencyManager.useFixture(tempDir.resolve("fixture_emergency.json"));
        EmergencyManager.setAsyncDispatch(false);

        ContactBook.clear();
        ContactBook.addContact("Dad", "919000000001");
        ContactBook.addContact("Ravi1", "919000000011");
        ContactBook.addContact("Ravi2", "919000000012");
        EmergencyManager.loadContacts();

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

            if (r.id().startsWith("@window") || r.phrase().startsWith("@window")) {
                String phrase = r.phrase().isBlank() ? r.id() : r.phrase();
                String title = phrase.replace("@window", "").trim();
                Ctx c = sessions.computeIfAbsent(r.session(), s -> {
                    try {
                        FakeSystemActions f = new FakeSystemActions();
                        return new Ctx(f, new ChatEngine("data/intents.csv", f, CLOCK));
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
                c.fake.activeWindowTitle = title;
                if (RECORD) {
                    recorded.add(String.join("\t", r.id(), r.session(), r.phrase(), "", "", ""));
                }
                continue;
            }
            Ctx c = sessions.computeIfAbsent(r.session(), s -> {
                try {
                    FakeSystemActions f = new FakeSystemActions();
                    return new Ctx(f, new ChatEngine("data/intents.csv", f, CLOCK));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            EmergencyManager.setNotifier((target, msg) -> c.fake.sendWhatsApp(target, msg));

            c.fake.calls.clear();
            if ("wa_unlock_1".equals(r.id())) {
                c.fake.screenLocked = true;
            }
            ChatEngine.ChatResult res;
            try {
                res = c.engine.getResponse(r.phrase());
            } catch (Throwable t) {
                res = new ChatEngine.ChatResult("CRASH: " + t.getClass().getSimpleName() + ": " + t.getMessage(), "crash", 0.0);
            } finally {
                if ("wa_unlock_1".equals(r.id())) {
                    c.fake.screenLocked = false;
                }
            }
            String actualCalls = String.join(";", c.fake.calls);

            if (RECORD) {
                recorded.add(String.join("\t", r.id(), r.session(), r.phrase(), res.intent, actualCalls, r.notes()));
                continue;
            }

            boolean ok = r.intent().equals(res.intent) && r.calls().equals(actualCalls);
            if ("emg_1b".equals(r.id()) || "emg_auto_1b".equals(r.id()) || "st_2".equals(r.id())) {
                ok = "jarvis_emergency".equals(res.intent)
                        && c.fake.calls.size() == 5
                        && c.fake.hasCalled("sendWhatsApp:919000000001:")
                        && c.fake.hasCalled("sendWhatsApp:919000000002:")
                        && c.fake.hasCalled("sendWhatsApp:919000000003:")
                        && c.fake.hasCalled("sendWhatsApp:919000000004:")
                        && c.fake.hasCalled("sendWhatsApp:919000000005:");
            }
            if (ok && ("emg_1".equals(r.id()) || "emg_2".equals(r.id()) || r.id().startsWith("emg_pos_")
                    || "emg_auto_1".equals(r.id()) || "emg_auto_2".equals(r.id())
                    || "st_1b".equals(r.id()) || "st_3a".equals(r.id()) || "st_4a".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("10 second") || !res.reply.toLowerCase().contains("cancel") || !res.reply.contains("112")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must mention 10 seconds, cancel, and 112: '%s'%n", r.id(), res.reply);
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
            if (ok && ("call_1".equals(r.id()) || "call_2".equals(r.id()))) {
                if (res.reply == null || !res.reply.toLowerCase().contains("confirm")) {
                    ok = false;
                    System.err.printf("FAIL %s: reply must request confirmation: '%s'%n", r.id(), res.reply);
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
