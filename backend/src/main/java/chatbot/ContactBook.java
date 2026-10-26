package chatbot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ContactBook
 * Automatically scans and imports full phone contact books from .vcf (vCard) and .csv files.
 * Provides high-speed lookups for WhatsApp automation across hundreds/thousands of contacts.
 */
public class ContactBook {

    private static volatile boolean testMode = Boolean.getBoolean("jarvis.test");
    private static volatile String dataFile = "data/all_contacts.json";

    public static boolean isTestMode() {
        return testMode || Boolean.getBoolean("jarvis.test");
    }

    public static synchronized void useFixture(java.nio.file.Path fixturePath) {
        testMode = true;
        loaded = true;
        dataFile = fixturePath != null ? fixturePath.toString() : "data/fixture_contacts.json";
        allEntries.clear();
        nameToPhone.clear();
        phoneToName.clear();
        load();
    }

    public static void setDataFile(String path) {
        dataFile = path != null ? path : "data/all_contacts.json";
    }

        public static synchronized void reset() {
        testMode = false;
        loaded = false;
        dataFile = "data/all_contacts.json";
        allEntries.clear();
        nameToPhone.clear();
        phoneToName.clear();
    }

    public static void resetDataFile() {
        dataFile = "data/all_contacts.json";
    }

    public static String getDataFile() {
        return dataFile;
    }
    private static final Map<String, String> nameToPhone = new HashMap<>(); // lowercase name -> normalized phone
    private static final Map<String, String> phoneToName = new HashMap<>();
    private static final List<ContactEntry> allEntries = new ArrayList<>();

    public static class ContactEntry {
        public String name;
        public String phone;

        public ContactEntry(String name, String phone) {
            this.name = name != null ? name.trim() : "";
            this.phone = phone != null ? normalizePhone(phone) : "";
        }
    }

    private static volatile boolean loaded = false;

    public static synchronized void ensureLoaded() {
        if (!loaded && !isTestMode()) {
            loaded = true;
            load();
            scanDesktopAndDownloads();
        }
    }

    public static String normalizePhone(String raw) {
        if (raw == null) return "";
        String clean = raw.replaceAll("[^0-9+]", "");
        if (clean.startsWith("+")) clean = clean.substring(1);
        if (clean.length() == 10 && (clean.startsWith("6") || clean.startsWith("7") || clean.startsWith("8") || clean.startsWith("9"))) {
            clean = "91" + clean;
        }
        return clean;
    }

    public static synchronized void load() {
        allEntries.clear();
        nameToPhone.clear();
        phoneToName.clear();

        File file = new File(dataFile);
        if (!file.exists()) return;

        try {
            String content = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            Pattern p = Pattern.compile("\\{\\s*\"name\"\\s*:\\s*\"([^\"]*)\"\\s*,\\s*\"phone\"\\s*:\\s*\"([^\"]*)\"\\s*\\}");
            Matcher m = p.matcher(content);
            while (m.find()) {
                String name = m.group(1).trim();
                String phone = normalizePhone(m.group(2));
                if (!name.isEmpty() && !phone.isEmpty()) {
                    addContactInternal(name, phone);
                }
            }
        } catch (Exception e) {
            System.err.println("Failed to load all_contacts.json: " + e.getMessage());
        }
    }

    public static synchronized void save() {
        ensureLoaded();
        try {
            File target = new File(dataFile);
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();

            StringBuilder sb = new StringBuilder();
            sb.append("[\n");
            for (int i = 0; i < allEntries.size(); i++) {
                ContactEntry c = allEntries.get(i);
                sb.append("  { \"name\": \"").append(escapeJson(c.name))
                  .append("\", \"phone\": \"").append(escapeJson(c.phone)).append("\" }");
                if (i < allEntries.size() - 1) sb.append(",");
                sb.append("\n");
            }
            sb.append("]\n");

            Files.writeString(target.toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Failed to save all_contacts.json: " + e.getMessage());
        }
    }

    public static synchronized void addContact(String name, String phone) {
        ensureLoaded();
        addContactInternal(name, phone);
    }

    public static synchronized boolean removeContact(String query) {
        ensureLoaded();
        if (query == null || query.isBlank()) return false;
        String q = query.trim().toLowerCase();
        boolean removed = false;
        Iterator<ContactEntry> it = allEntries.iterator();
        while (it.hasNext()) {
            ContactEntry entry = it.next();
            if (entry.name.equalsIgnoreCase(q) || entry.phone.equals(q)) {
                it.remove();
                nameToPhone.remove(entry.name.toLowerCase());
                phoneToName.remove(entry.phone);
                removed = true;
            }
        }
        if (removed) {
            save();
        }
        return removed;
    }

    public static synchronized void clear() {
        allEntries.clear();
        nameToPhone.clear();
        phoneToName.clear();
    }

    private static void addContactInternal(String name, String phone) {
        String cleanPhone = normalizePhone(phone);
        if (name == null || name.isBlank() || cleanPhone.isEmpty()) return;

        allEntries.add(new ContactEntry(name, cleanPhone));
        nameToPhone.put(name.toLowerCase(), cleanPhone);
        phoneToName.put(cleanPhone, name);
    }

    /**
     * Imports contacts from a .vcf (vCard) file using high-speed streaming BufferedReader.
     * Supports vCard 2.1, 3.0, and 4.0 formats from Google Contacts, Samsung, iPhone.
     */
    public static synchronized int importFromVcf(File file) {
        if (file == null || !file.exists()) return 0;
        int count = 0;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            String currentFn = "";
            String currentN = "";
            List<String> currentTels = new ArrayList<>();
            boolean inVcard = false;

            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.equalsIgnoreCase("BEGIN:VCARD")) {
                    inVcard = true;
                    currentFn = "";
                    currentN = "";
                    currentTels.clear();
                } else if (line.equalsIgnoreCase("END:VCARD")) {
                    if (inVcard) {
                        String name = !currentFn.isBlank() ? currentFn : currentN;
                        if (!currentTels.isEmpty()) {
                            for (String rawPhone : currentTels) {
                                String normPhone = normalizePhone(rawPhone);
                                if (normPhone.length() >= 7) {
                                    String finalName = !name.isBlank() ? name : "Contact " + normPhone;
                                    if (!phoneToName.containsKey(normPhone)) {
                                        addContactInternal(finalName, normPhone);
                                        count++;
                                    }
                                }
                            }
                        }
                    }
                    inVcard = false;
                } else if (inVcard) {
                    if (line.toUpperCase().startsWith("FN:") || line.toUpperCase().startsWith("FN;")) {
                        int idx = line.indexOf(':');
                        if (idx != -1) currentFn = line.substring(idx + 1).trim();
                    } else if (line.toUpperCase().startsWith("N:") || line.toUpperCase().startsWith("N;")) {
                        int idx = line.indexOf(':');
                        if (idx != -1) {
                            String[] parts = line.substring(idx + 1).trim().split(";");
                            StringBuilder sb = new StringBuilder();
                            for (int i = parts.length - 1; i >= 0; i--) {
                                if (!parts[i].isBlank()) sb.append(parts[i].trim()).append(" ");
                            }
                            currentN = sb.toString().trim();
                        }
                    } else if (line.toUpperCase().startsWith("TEL:") || line.toUpperCase().startsWith("TEL;")) {
                        int idx = line.indexOf(':');
                        if (idx != -1) {
                            currentTels.add(line.substring(idx + 1).trim());
                        }
                    }
                }
            }

            save();
        } catch (Exception e) {
            System.err.println("Error importing VCF from " + file.getName() + ": " + e.getMessage());
        }

        return count;
    }

    /**
     * Imports contacts from a CSV file (Google Contacts CSV or standard Name, Phone CSV).
     */
    public static synchronized int importFromCsv(File file) {
        if (file == null || !file.exists()) return 0;
        int count = 0;

        try {
            List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
            if (lines.isEmpty()) return 0;

            String header = lines.get(0).toLowerCase();
            int nameIdx = -1;
            int phoneIdx = -1;

            String[] headerCols = header.split(",");
            for (int i = 0; i < headerCols.length; i++) {
                String col = headerCols[i].replace("\"", "").trim();
                if (col.equals("name") || col.contains("display name") || col.contains("first name") || col.equals("fn")) {
                    if (nameIdx == -1) nameIdx = i;
                }
                if (col.equals("phone") || col.contains("mobile") || col.contains("phone 1 - value") || col.contains("tel")) {
                    if (phoneIdx == -1) phoneIdx = i;
                }
            }

            if (nameIdx == -1) nameIdx = 0;
            if (phoneIdx == -1) phoneIdx = 1;

            for (int i = 1; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty()) continue;
                String[] cols = line.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
                if (cols.length > Math.max(nameIdx, phoneIdx)) {
                    String name = cols[nameIdx].replace("\"", "").trim();
                    String phone = normalizePhone(cols[phoneIdx].replace("\"", "").trim());
                    if (!name.isEmpty() && phone.length() >= 7) {
                        addContactInternal(name, phone);
                        count++;
                    }
                }
            }

            save();
        } catch (Exception e) {
            System.err.println("Error importing CSV from " + file.getName() + ": " + e.getMessage());
        }

        return count;
    }

    /**
     * Automatically scans user Desktop and Downloads for any .vcf or contacts.csv files and auto-imports.
     */
    public static synchronized int scanDesktopAndDownloads() {
        if (isTestMode()) return 0;
        int totalImported = 0;
        String userHome = System.getProperty("user.home");
        File[] scanDirs = new File[] {
            new File(userHome, "Desktop"),
            new File(userHome, "Downloads"),
            new File("data")
        };

        for (File dir : scanDirs) {
            if (!dir.exists() || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                String nameLower = f.getName().toLowerCase();
                if (nameLower.endsWith(".vcf")) {
                    totalImported += importFromVcf(f);
                } else if (nameLower.endsWith(".csv") && (nameLower.contains("contact") || nameLower.contains("phone"))) {
                    totalImported += importFromCsv(f);
                }
            }
        }

        return totalImported;
    }

    /**
     * Searches for a contact's phone number by name or partial query.
     */
    public static synchronized String findPhone(String query) {
        ensureLoaded();
        if (query == null || query.isBlank()) return null;
        String q = query.trim().toLowerCase();

        // 1. Exact match
        if (nameToPhone.containsKey(q)) {
            return nameToPhone.get(q);
        }

        // 2. Starts with query
        for (Map.Entry<String, String> entry : nameToPhone.entrySet()) {
            if (entry.getKey().startsWith(q)) {
                return entry.getValue();
            }
        }

        // 3. Substring match
        for (Map.Entry<String, String> entry : nameToPhone.entrySet()) {
            if (entry.getKey().contains(q) || q.contains(entry.getKey())) {
                return entry.getValue();
            }
        }

        return null;
    }

    /**
     * Searches and returns all matching contacts for a query, deduplicated by phone number.
     * Orders exact matches first, then word/prefix matches, then substring matches.
     */
    public static synchronized List<ContactEntry> searchContacts(String query, int maxResults) {
        ensureLoaded();
        if (query == null || query.isBlank()) return Collections.emptyList();
        String q = query.trim().toLowerCase();
        List<ContactEntry> exactMatches = new ArrayList<>();
        List<ContactEntry> wordMatches = new ArrayList<>();
        List<ContactEntry> substringMatches = new ArrayList<>();
        Set<String> seenPhones = new HashSet<>();

        for (ContactEntry entry : allEntries) {
            String nameLower = entry.name.toLowerCase();
            if (seenPhones.contains(entry.phone)) continue;

            if (nameLower.equals(q)) {
                exactMatches.add(entry);
                seenPhones.add(entry.phone);
            } else if (nameLower.startsWith(q) || containsWord(nameLower, q)) {
                wordMatches.add(entry);
                seenPhones.add(entry.phone);
            } else if (nameLower.contains(q)) {
                substringMatches.add(entry);
                seenPhones.add(entry.phone);
            }
        }

        List<ContactEntry> result = new ArrayList<>();
        result.addAll(exactMatches);
        result.addAll(wordMatches);
        result.addAll(substringMatches);

        if (result.size() > maxResults) {
            return new ArrayList<>(result.subList(0, maxResults));
        }
        return result;
    }

    private static boolean containsWord(String source, String word) {
        String[] tokens = source.split("[\\s,._-]+");
        for (String t : tokens) {
            if (t.equalsIgnoreCase(word)) return true;
        }
        return false;
    }

    public static synchronized int getTotalContactsCount() {
        ensureLoaded();
        return allEntries.size();
    }

    public static synchronized List<ContactEntry> getAllContacts() {
        ensureLoaded();
        return new ArrayList<>(allEntries);
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public static synchronized boolean hasContact(String name) {
        ensureLoaded();
        if (name == null || name.isBlank()) return false;
        return nameToPhone.containsKey(name.trim().toLowerCase());
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) return "+91 *****0000";
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() < 4) return "+91 *****0000";
        String last4 = digits.substring(digits.length() - 4);
        return "+91 *****" + last4;
    }

    public static String validateAndNormalizeName(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        if (trimmed.matches("^[A-Za-z][A-Za-z ]{0,29}$")) {
            return trimmed;
        }
        return null;
    }

    public static String validateAndNormalizePhone(String raw) {
        if (raw == null) return null;
        String clean = raw.replaceAll("[^0-9+]", "");
        if (clean.startsWith("+")) clean = clean.substring(1);
        if (clean.length() == 10 && (clean.startsWith("6") || clean.startsWith("7") || clean.startsWith("8") || clean.startsWith("9"))) {
            clean = "91" + clean;
        }
        if (clean.length() < 10 || clean.length() > 13) return null;
        return clean;
    }

    public static String capitalize(String str) {
        if (str == null || str.isBlank()) return "";
        String[] words = str.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!w.isEmpty()) {
                sb.append(Character.toUpperCase(w.charAt(0)));
                if (w.length() > 1) {
                    sb.append(w.substring(1).toLowerCase());
                }
                sb.append(" ");
            }
        }
        return sb.toString().trim();
    }

}
