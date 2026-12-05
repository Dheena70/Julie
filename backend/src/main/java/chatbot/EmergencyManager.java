package chatbot;

import java.time.Clock;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EmergencyManager
 * Manages family emergency contacts, stores contacts in data/emergency_contacts.json,
 * and executes autonomous multi-recipient emergency SOS broadcasts across WhatsApp.
 */
public class EmergencyManager {

    private static volatile boolean testMode = Boolean.getBoolean("jarvis.test");
    private static volatile String dataFile = "data/emergency_contacts.json";

    public static boolean isTestMode() {
        return testMode || Boolean.getBoolean("jarvis.test");
    }

    public static synchronized void useFixture(java.nio.file.Path fixturePath) {
        testMode = true;
        loaded = true;
        dataFile = fixturePath != null ? fixturePath.toString() : "data/fixture_emergency.json";
        contacts.clear();
        loadContacts();
    }

    public static void setDataFile(String path) {
        dataFile = path != null ? path : "data/emergency_contacts.json";
    }

        public static synchronized void reset() {
        testMode = false;
        loaded = false;
        dataFile = "data/emergency_contacts.json";
        contacts.clear();
        resetNotifier();
    }

    public static void resetDataFile() {
        dataFile = "data/emergency_contacts.json";
    }

    public static String getDataFile() {
        return dataFile;
    }

    @FunctionalInterface
    public interface EmergencyNotifier {
        void notify(String target, String message) throws Exception;
    }

    private static final EmergencyNotifier DEFAULT_NOTIFIER = (target, message) -> SystemController.sendWhatsApp(target, message);
    private static volatile chatbot.system.SystemActions actions = new chatbot.system.RealSystemActions();
    private static volatile Clock clock = Clock.systemDefaultZone();
    private static volatile long fallbackRetryDelayMs = 30000;

    public static void setFallbackRetryDelayMs(long ms) {
        fallbackRetryDelayMs = ms;
    }

    public static void setSystemActions(chatbot.system.SystemActions customActions) {
        actions = customActions != null ? customActions : new chatbot.system.RealSystemActions();
    }
    private static volatile EmergencyNotifier whatsAppNotifier = DEFAULT_NOTIFIER;
    private static volatile EmergencyNotifier telegramNotifier = new TelegramEmergencyNotifier();
    private static volatile boolean asyncDispatch = !isTestMode();

    public static void setClock(Clock c) {
        clock = c != null ? c : Clock.systemDefaultZone();
    }

    public static void setNotifier(EmergencyNotifier customNotifier) {
        whatsAppNotifier = customNotifier != null ? customNotifier : DEFAULT_NOTIFIER;
    }

    public static void setTelegramNotifier(EmergencyNotifier customTelegramNotifier) {
        telegramNotifier = customTelegramNotifier;
    }

    public static EmergencyNotifier getNotifier() {
        return whatsAppNotifier;
    }

    public static EmergencyNotifier getTelegramNotifier() {
        return telegramNotifier;
    }

    public static void resetNotifier() {
        whatsAppNotifier = DEFAULT_NOTIFIER;
        telegramNotifier = new TelegramEmergencyNotifier();
        asyncDispatch = !isTestMode();
        actions = new chatbot.system.RealSystemActions();
    }

    public static void setAsyncDispatch(boolean async) {
        asyncDispatch = async;
    }

    public static boolean isAsyncDispatch() {
        return asyncDispatch;
    }

    public static synchronized void clear() {
        contacts.clear();
    }

    private static final List<Contact> contacts = new ArrayList<>();

    public static class Contact {
        public String relation;
        public String name;
        public String contactAlias;
        public String phone;

        public Contact(String relation, String name, String contactAlias, String phone) {
            this.relation = relation != null ? relation : "Family";
            this.name = name != null ? name : relation;
            this.contactAlias = (contactAlias != null && !contactAlias.isBlank()) ? contactAlias : this.name;
            this.phone = phone != null ? phone : "";
        }

        public Contact(String relation, String name, String phone) {
            this(relation, name, name, phone);
        }
    }

    private static volatile boolean loaded = false;

    public static synchronized void ensureLoaded() {
        if (!loaded && !isTestMode()) {
            loaded = true;
            loadContacts();
        }
    }

    private static String extractField(String block, String key) {
        Pattern p = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher m = p.matcher(block);
        return m.find() ? m.group(1).trim() : "";
    }

    /** Loads emergency contacts from data/emergency_contacts.json or sets defaults. */
    public static synchronized void loadContacts() {
        contacts.clear();
        File file = new File(dataFile);
        if (file.exists()) {
            try {
                String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
                Pattern objPattern = Pattern.compile("\\{([^{}]+)\\}");
                Matcher objMatcher = objPattern.matcher(content);
                while (objMatcher.find()) {
                    String block = objMatcher.group(1);
                    String rel = extractField(block, "relation");
                    String name = extractField(block, "name");
                    String contactAlias = extractField(block, "contact");
                    String phone = extractField(block, "phone");
                    if (!rel.isEmpty() || !name.isEmpty() || !phone.isEmpty()) {
                        contacts.add(new Contact(rel, name, contactAlias, phone));
                    }
                }
            } catch (Exception e) {
                System.err.println("Failed to read emergency_contacts.json: " + e.getMessage());
            }
        }

        if (contacts.isEmpty()) {
            File privateFile = new File("data/private/emergency_contacts.json");
            if (privateFile.exists() && !isTestMode()) {
                dataFile = privateFile.getPath();
                loadContacts();
            }
            if (contacts.isEmpty()) {
                File exampleFile = new File("data/private/emergency_contacts.json.example");
                if (exampleFile.exists()) {
                    dataFile = exampleFile.getPath();
                    loadContacts();
                }
            }
        }
    }

    /** Saves emergency contacts to disk. */
    public static synchronized void saveContacts() {
        try {
            File target = new File(dataFile);
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();

            StringBuilder sb = new StringBuilder();
            sb.append("[\n");
            for (int i = 0; i < contacts.size(); i++) {
                Contact c = contacts.get(i);
                sb.append("  { \"relation\": \"").append(escapeJson(c.relation))
                  .append("\", \"name\": \"").append(escapeJson(c.name))
                  .append("\", \"contact\": \"").append(escapeJson(c.contactAlias))
                  .append("\", \"phone\": \"").append(escapeJson(c.phone)).append("\" }");
                if (i < contacts.size() - 1) sb.append(",");
                sb.append("\n");
            }
            sb.append("]\n");

            Files.writeString(target.toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Failed to save emergency_contacts.json: " + e.getMessage());
        }
    }

    public static synchronized List<Contact> getContacts() {
        ensureLoaded();
        return new ArrayList<>(contacts);
    }

    public static synchronized String getContactsJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        for (int i = 0; i < contacts.size(); i++) {
            Contact c = contacts.get(i);
            sb.append("{\"relation\":\"").append(escapeJson(c.relation))
              .append("\",\"name\":\"").append(escapeJson(c.name))
              .append("\",\"contact\":\"").append(escapeJson(c.contactAlias))
              .append("\",\"phone\":\"").append(escapeJson(c.phone)).append("\"}");
            if (i < contacts.size() - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }

    /** Looks up phone number for alias (e.g. brother, mom, dad, amma, appa, dinesh, vinith, aravind, gayathri, deepa). */
    public static synchronized String findPhoneFor(String query) {
        if (query == null) return null;
        String q = query.trim().toLowerCase();

        // 1. Direct equality check
        for (Contact c : contacts) {
            if (c.phone != null && !c.phone.isBlank()) {
                if (c.relation.equalsIgnoreCase(q) || c.name.equalsIgnoreCase(q) || (c.contactAlias != null && c.contactAlias.equalsIgnoreCase(q))) {
                    return c.phone.trim();
                }
            }
        }

        // 2. Substring match
        for (Contact c : contacts) {
            if (c.phone != null && !c.phone.isBlank()) {
                if (c.name != null && !c.name.isBlank() && q.contains(c.name.toLowerCase())) {
                    return c.phone.trim();
                }
                if (c.contactAlias != null && !c.contactAlias.isBlank() && q.contains(c.contactAlias.toLowerCase())) {
                    return c.phone.trim();
                }
            }
        }

        // 3. Family role nicknames (Tanglish & Tamil script) and pronouns
        if (q.contains("annan") || q.contains("dinesh") || q.contains("1st brother") || q.contains("first brother") || q.contains("periya brother") || q.contains("அண்ணன்") || q.contains("தினேஷ்")
                || q.equals("avan") || q.equals("avanuku") || q.equals("he") || q.equals("him")
                || q.contains("அவன்") || q.contains("அவனுக்கு")) {
            for (Contact c : contacts) {
                if (c.name.equalsIgnoreCase("dinesh") || c.relation.contains("1st")) return c.phone.trim();
            }
        }
        if (q.contains("vinith") || q.contains("2nd brother") || q.contains("second brother") || q.contains("வினீத்")) {
            for (Contact c : contacts) {
                if (c.name.toLowerCase().contains("vinith") || c.relation.contains("2nd")) return c.phone.trim();
            }
        }
        if (q.contains("aravind") || q.contains("3rd brother") || q.contains("third brother") || q.contains("chinna brother") || q.contains("அரவிந்த்")) {
            for (Contact c : contacts) {
                if (c.name.toLowerCase().contains("aravind") || c.relation.contains("3rd")) return c.phone.trim();
            }
        }
        if (q.contains("gayathri") || q.contains("manni") || q.contains("sister in law") || q.contains("anni") || q.contains("மன்னி") || q.contains("காயத்ரி")) {
            for (Contact c : contacts) {
                if (c.name.toLowerCase().contains("gayathri") || c.relation.toLowerCase().contains("sister in law")) return c.phone.trim();
            }
        }
        if (q.contains("rajaram") || q.contains("dad") || q.contains("appa") || q.contains("father") || q.contains("அப்பா") || q.contains("ராஜாராம்")) {
            for (Contact c : contacts) {
                if (c.name.toLowerCase().contains("rajaram") || c.relation.toLowerCase().contains("dad")) return c.phone.trim();
            }
        }
        if (q.contains("mom") || q.contains("amma") || q.contains("mother") || q.contains("அம்மா")) {
            for (Contact c : contacts) {
                if (c.relation.toLowerCase().contains("mom") || c.name.toLowerCase().contains("mom")) return c.phone.trim();
            }
        }

        return null;
    }

    /** Looks up friendly display name for a phone number or target query. */
    public static synchronized String findNameForPhone(String rawPhone) {
        if (rawPhone == null) return null;
        String digits = rawPhone.replaceAll("[^0-9]", "");
        for (Contact c : contacts) {
            String cDigits = c.phone != null ? c.phone.replaceAll("[^0-9]", "") : "";
            if (!cDigits.isEmpty() && (digits.endsWith(cDigits) || cDigits.endsWith(digits))) {
                return c.name + " (" + c.relation + ")";
            }
        }
        return null;
    }

    /** Updates or adds a contact phone. */
    public static synchronized boolean setContactPhone(String relation, String phone) {
        return setContactDetails(relation, null, phone);
    }

    /** Updates or adds a contact with specific name and phone. */
    public static synchronized boolean setContactDetails(String relation, String name, String phone) {
        if (relation == null) return false;
        String relClean = relation.trim();
        String nameClean = (name != null && !name.isBlank()) ? name.trim() : relClean;
        String phoneClean = phone != null ? phone.replaceAll("[^0-9+]", "") : "";
        boolean updated = false;

        for (Contact c : contacts) {
            if (c.relation.equalsIgnoreCase(relClean) || c.name.equalsIgnoreCase(relClean)
                    || (relClean.toLowerCase().contains("brother") && c.relation.toLowerCase().contains("brother"))
                    || (relClean.toLowerCase().contains("mom") && c.relation.toLowerCase().contains("mom"))
                    || (relClean.toLowerCase().contains("dad") && c.relation.toLowerCase().contains("dad"))) {
                if (name != null && !name.isBlank()) c.name = nameClean;
                if (!phoneClean.isEmpty()) c.phone = phoneClean;
                updated = true;
                break;
            }
        }

        if (!updated) {
            contacts.add(new Contact(relClean, nameClean, phoneClean));
        }

        saveContacts();
        return true;
    }

    /**
     * Permanently removes a contact matching the query (by relation, name, alias, or phone).
     */
    public static synchronized boolean removeContact(String query) {
        if (query == null || query.isBlank()) return false;
        String q = query.trim().toLowerCase();
        boolean removed = contacts.removeIf(c ->
            c.relation.equalsIgnoreCase(q) ||
            c.name.equalsIgnoreCase(q) ||
            (c.contactAlias != null && c.contactAlias.equalsIgnoreCase(q)) ||
            (q.contains("girlfriend") && c.relation.toLowerCase().contains("girlfriend")) ||
            (q.contains("gf") && c.relation.toLowerCase().contains("girlfriend")) ||
            (q.contains("deepa") && c.name.toLowerCase().contains("deepa")) ||
            (q.contains("paithiyagari") && (c.name.toLowerCase().contains("paithiyagari") || (c.contactAlias != null && c.contactAlias.toLowerCase().contains("paithiyagari")))) ||
            (c.phone != null && c.phone.equals(q))
        );
        if (removed) {
            saveContacts();
        }
        return removed;
    }

    /**
     * Resolves live GPS/City coordinates fallback via IP Geolocation API.
     */
    public static String resolveLiveLocationUrl() {
        if (isTestMode()) {
            return "https://maps.google.com/?q=13.0827,80.2707"; // Deterministic fallback in test mode
        }
        try {
            java.net.URI uri = java.net.URI.create("http://ip-api.com/json");
            java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(3))
                    .build();
            java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder(uri)
                    .timeout(java.time.Duration.ofSeconds(3))
                    .GET()
                    .build();
            java.net.http.HttpResponse<String> res = client.send(req, java.net.http.HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                String body = res.body();
                Matcher m = Pattern.compile("\"lat\"\\s*:\\s*([0-9.-]+)\\s*,\\s*\"lon\"\\s*:\\s*([0-9.-]+)").matcher(body);
                if (m.find()) {
                    return "https://maps.google.com/?q=" + m.group(1) + "," + m.group(2);
                }
            }
        } catch (Exception e) {
            System.err.println("Location resolution fallback error: " + e.getMessage());
        }
        return "https://maps.google.com/?q=13.0827,80.2707"; // Chennai coordinates fallback
    }

    public static synchronized String broadcastEmergency(String customAlert) {
        return broadcastEmergency(customAlert, null);
    }

    /**
     * Broadcasts an Emergency SOS alert with Live Google Maps Location to ALL family members in the contacts list.
     */
    public static synchronized String broadcastEmergency(String customAlert, String locationUrl) {
        ensureLoaded();
        String timestamp = LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("hh:mm a, dd MMM yyyy"));

        String mapsLink = (locationUrl != null && !locationUrl.isBlank()) ? locationUrl.trim() : resolveLiveLocationUrl();

        StringBuilder msgBuilder = new StringBuilder();
        msgBuilder.append("[EMERGENCY] URGENT SOS ALERT:\n");
        if (customAlert != null && !customAlert.isBlank()) {
            msgBuilder.append(customAlert.trim()).append("\n\n");
        } else {
            msgBuilder.append("I need immediate help and assistance! Please call or reach out to me right now.\n")
                      .append("(எனக்கு உடனே உதவி தேவை! தயவுசெய்து உடனடியாக என்னை தொடர்பு கொள்ளவும்.)\n\n");
        }

        if (mapsLink != null && !mapsLink.isBlank()) {
            msgBuilder.append("[LOCATION] LIVE LOCATION (Google Maps):\n")
                      .append(mapsLink).append("\n\n");
        }

        msgBuilder.append("[TIME] Time: ").append(timestamp).append("\n")
                  .append("[STATUS] Status: PRIORITY HIGH\n")
                  .append("Sent via JARVIS Autonomous Personal Emergency Protocol.");

        String alertMsg = msgBuilder.toString();

        List<Contact> targets = new ArrayList<>(contacts);
        if (targets.isEmpty()) {
            targets.add(new Contact("Family", "Family", ""));
        }

        StringBuilder log = new StringBuilder();
        log.append("EMERGENCY PROTOCOL ACTIVATED: Broadcasting SOS with Live Location to all family members:\n");

        java.util.concurrent.atomic.AtomicBoolean telegramAttempted = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicBoolean telegramDelivered = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicReference<String> telegramError = new java.util.concurrent.atomic.AtomicReference<>(null);

        String familyMsg = "[EMERGENCY] URGENT SOS ALERT\n"
                + "Time: " + timestamp + " (IST)\n"
                + "Julie could not confirm he is OK. Please call him now. If no answer, call 112.";

        // 1. Telegram Emergency Channel Dispatch (Started Concurrently)
        Thread telegramThread = null;
        if (telegramNotifier instanceof TelegramEmergencyNotifier ten) {
            if (ten.isConfigured()) {
                telegramAttempted.set(true);
                telegramThread = new Thread(() -> {
                    try {
                        ten.notify(null, familyMsg);
                        telegramDelivered.set(true);
                    } catch (Exception e) {
                        telegramError.set(e.getMessage());
                    }
                }, "Julie-Emergency-Telegram");
                telegramThread.start();
            }
        } else if (telegramNotifier != null) {
            telegramAttempted.set(true);
            telegramThread = new Thread(() -> {
                try {
                    telegramNotifier.notify("telegram_emergency_group", familyMsg);
                    telegramDelivered.set(true);
                } catch (Exception e) {
                    telegramError.set(e.getMessage());
                }
            }, "Julie-Emergency-Telegram");
            telegramThread.start();
        }

        // 2. WhatsApp Emergency Contact Dispatch (Started Concurrently)
        boolean isAsync = asyncDispatch && !isTestMode();
        List<String> failedContacts = java.util.Collections.synchronizedList(new ArrayList<>());
        Runnable whatsAppTask = () -> {
            for (int i = 0; i < targets.size(); i++) {
                Contact c = targets.get(i);
                try {
                    String target = (c.phone != null && !c.phone.isBlank()) ? c.phone : c.contactAlias;
                    whatsAppNotifier.notify(target, alertMsg);
                    if (isAsync) {
                        Thread.sleep(7500);
                    }
                } catch (Exception e) {
                    failedContacts.add(c.name);
                    System.err.println("Emergency broadcast to " + c.name + " failed: " + e.getMessage());
                }
            }
        };

        Thread whatsAppThread = new Thread(whatsAppTask, "Julie-Emergency-WhatsApp");
        whatsAppThread.start();

        // Join Telegram with deadline (8.5s) to summarize status in log
        if (telegramThread != null) {
            try {
                telegramThread.join(8500);
                if (telegramThread.isAlive()) {
                    telegramError.compareAndSet(null, "Timeout exceeded");
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        // If synchronous dispatch mode (e.g. tests), join WhatsApp thread too
        if (!isAsync) {
            try {
                whatsAppThread.join();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        if (telegramAttempted.get()) {
            if (telegramDelivered.get()) {
                log.append("- Telegram Emergency Channel: DELIVERED\n");
            } else {
                log.append("- Telegram Emergency Channel: FAILED (").append(telegramError.get() != null ? telegramError.get() : "Error").append(")\n");
            }
        }

        // 3. Fallback background retry if Telegram channel failed (30s delay in prod, configurable in test)
        if (telegramAttempted.get() && !telegramDelivered.get() && (!isTestMode() || fallbackRetryDelayMs < 1000)) {
            Thread retryThread = new Thread(() -> {
                try {
                    if (fallbackRetryDelayMs > 0) {
                        Thread.sleep(fallbackRetryDelayMs);
                    }
                    if (telegramNotifier instanceof TelegramEmergencyNotifier ten) {
                        ten.notify(null, familyMsg);
                    } else if (telegramNotifier != null) {
                        telegramNotifier.notify("telegram_emergency_group", familyMsg);
                    }
                    SecurityGuard.getInstance().logAudit("Telegram emergency alert retry succeeded after " + fallbackRetryDelayMs + "ms");
                } catch (Exception e) {
                    SecurityGuard.getInstance().logAudit("Telegram emergency alert retry failed: " + e.getMessage());
                    actions.speak("ALERT FAILED, call 112");
                }
            }, "Julie-Emergency-Retry");
            retryThread.setDaemon(true);
            retryThread.start();
        }

        for (Contact c : targets) {
            String contactInfo = c.relation + " - " + c.name + " (" + (c.phone.isBlank() ? c.contactAlias : c.phone) + ")";
            log.append("- ").append(contactInfo).append(" : DISPATCH QUEUED\n");
        }
        if (!failedContacts.isEmpty()) {
            log.append("\nAlert failed for ").append(String.join(", ", failedContacts)).append(", Boss, call manually!\n");
        }
        log.append("[GPS] Live GPS Map Link: ").append(mapsLink).append("\n");
        log.append(String.format("Alert attempted for %d contacts. I cannot confirm delivery via desktop automation, please call to verify, Boss!\n", targets.size()));
        log.append("In case of extreme emergency, please call 112 immediately.");

        return log.toString();
    }

    /**
     * Broadcasts a standard, non-emergency WhatsApp message to ALL registered family members.
     */
    public static synchronized String broadcastFamilyMessage(String message) {
        ensureLoaded();
        if (message == null || message.isBlank()) {
            message = "Hi from Jarvis!";
        }
        final String cleanMsg = message.trim();

        if (contacts.isEmpty()) {
            loadContacts();
        }
        final List<Contact> targets = new ArrayList<>(contacts);

        Runnable task = () -> {
            for (int i = 0; i < targets.size(); i++) {
                Contact c = targets.get(i);
                try {
                    String target = (c.phone != null && !c.phone.isBlank()) ? c.phone : c.contactAlias;
                    whatsAppNotifier.notify(target, cleanMsg);
                    if (asyncDispatch) {
                        Thread.sleep(7500);
                    }
                } catch (Exception e) {
                    System.err.println("Family broadcast to " + c.name + " failed: " + e.getMessage());
                }
            }
        };
        if (asyncDispatch) {
            new Thread(task).start();
        } else {
            task.run();
        }

        StringBuilder log = new StringBuilder();
        log.append("Broadcasting WhatsApp message to all family members:\n");
        log.append("Message: \"").append(cleanMsg).append("\"\n\n");
        for (Contact c : targets) {
            String contactInfo = c.relation + " - " + c.name + " (" + (c.phone.isBlank() ? c.contactAlias : c.phone) + ")";
            log.append("• ").append(contactInfo).append(" : QUEUED\n");
        }
        log.append("\nDispatching sequentially to all family members, Sir!");
        return log.toString();
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public static synchronized boolean isProtectedFamilyName(String query) {
        if (query == null || query.isBlank()) return false;
        ensureLoaded();
        String q = query.trim().toLowerCase();
        java.util.Set<String> staticFamilyWords = java.util.Set.of(
            "dad", "appa", "father", "mom", "amma", "mother",
            "brother", "annan", "sister", "dinesh", "rajaram",
            "vinith", "aravind", "gayathri", "family"
        );
        if (staticFamilyWords.contains(q)) return true;
        for (Contact c : contacts) {
            if (c.relation != null && c.relation.trim().equalsIgnoreCase(q)) return true;
            if (c.name != null && c.name.trim().equalsIgnoreCase(q)) return true;
            if (c.contactAlias != null && c.contactAlias.trim().equalsIgnoreCase(q)) return true;
        }
        return false;
    }

}
