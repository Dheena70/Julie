package chatbot.chat;

import chatbot.ChatEngine;
import chatbot.MemoryVault;
import chatbot.ProactiveManager;
import chatbot.SecurityGuard;
import chatbot.system.ChromeProfileHelper;
import chatbot.system.SystemActions;
import chatbot.system.UserFileHelper;
import java.io.File;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic local offline assistant for Julie.
 * Handles OS control, Chrome profile/Gmail launches, file lookup, MemoryVault recall,
 * work session & health telemetry, safe math, and clean offline explanations whenever
 * internet/cloud AI is unreachable or unconfigured.
 *
 * Architecture rule: uses SystemActions/helpers only; zero direct SystemController calls.
 */
public final class OfflineAssistant {

    private static final Pattern ARITHMETIC_PATTERN =
            Pattern.compile("(?i)(?:calculate|calc|eval|solve|what is|what's|whats|evlo)?\\s*([-+0-9.*/()%\\s]{3,60})\\s*\\??");

    private OfflineAssistant() {}

    public static boolean isNetworkUnavailableError(Throwable t) {
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth++ < 8) {
            if (cur instanceof UnknownHostException
                    || cur instanceof ConnectException
                    || cur instanceof NoRouteToHostException
                    || cur instanceof HttpConnectTimeoutException
                    || cur instanceof HttpTimeoutException
                    || cur instanceof SocketException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String low = msg.toLowerCase(Locale.ROOT);
                if (low.contains("unresolved")
                        || low.contains("timed out")
                        || low.contains("unknownhost")
                        || low.contains("connect")
                        || low.contains("network is unreachable")
                        || low.contains("could not reach any configured ai service")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    public static boolean isOfflineStatusReply(String reply) {
        if (reply == null) return true;
        String low = reply.toLowerCase(Locale.ROOT);
        return low.contains("could not reach any configured ai service")
                || low.contains("ai request timed out or hit an error");
    }

    /**
     * Produces a helpful offline response without network access.
     * Never returns null or raw stack-trace style exceptions.
     */
    public static String answerOffline(
            String userMessage,
            ChatEngine.ChatResult engineResult,
            SystemActions actions,
            Throwable aiError) {
        String raw = userMessage == null ? "" : userMessage.trim();
        String lower = raw.toLowerCase(Locale.ROOT);

        // 1. Offline status / connectivity inquiry
        if (lower.contains("offline mode") || lower.contains("offline ah") || lower.contains("no internet")
                || lower.contains("no data") || lower.contains("internet illa") || lower.contains("net illa")
                || lower.contains("are you online") || lower.contains("online or offline")) {
            return "[Offline Mode Active] Internet/network unreachable right now, Boss, so cloud AI search is paused. "
                    + "All local Julie systems work 100% offline: app launches, Chrome profiles, battery/disk/system telemetry, "
                    + "file search, MemoryVault, reminders, math, time/date, and Security Sentinel.";
        }

        // 2. Gmail or explicit Chrome profile open offline
        if (lower.contains("gmail") && (lower.contains("open") || lower.contains("launch") || lower.contains("kaatu") || lower.contains("kattu"))) {
            ChromeProfileHelper.Resolution res = ChromeProfileHelper.resolveProfile("Thala");
            if (res.ok()) {
                return ChromeProfileHelper.launchChrome("Thala", "https://mail.google.com/mail/u/0/#inbox")
                        + " (Offline mode: page content requires internet once connected.)";
            }
        }
        if (lower.contains("chrome") && (lower.contains("open") || lower.contains("launch"))) {
            String hint = detectProfileHint(lower);
            ChromeProfileHelper.Resolution res = ChromeProfileHelper.resolveProfile(hint);
            if (res.isPrivate()) {
                SecurityGuard.SecurityAssessment assess =
                        SecurityGuard.getInstance().assessAction("open_private_chrome_profile", res.displayName() + "|", "offline");
                if (!assess.allowedImmediately) {
                    return "[CONFIRMATION REQUIRED] Profile '" + res.displayName()
                            + "' is Private (Friend) and needs explicit approval token: " + assess.approvalToken;
                }
            }
            return res.ok() ? ChromeProfileHelper.launchChrome(hint, null) : res.message();
        }

        // 3. Work session / fatigue / health check offline
        if (lower.contains("how long") || lower.contains("work session") || lower.contains("session status")
                || lower.contains("focus time") || lower.contains("evlo neram")) {
            return ProactiveManager.getInstance().getWorkSessionReport();
        }

        // 4. Local Desktop / Documents / Downloads file finder offline (no PowerShell)
        if ((lower.contains("find") || lower.contains("search") || lower.contains("where is") || lower.contains("enga irukku"))
                && (lower.contains("resume") || lower.contains("cv") || lower.contains("pdf") || lower.contains("file"))) {
            String query = lower.contains("resume") || lower.contains("cv") ? "resume"
                    : (lower.contains("pdf") ? ".pdf" : extractLastKeyword(lower));
            List<File> found = UserFileHelper.findFiles(query);
            if (found.isEmpty()) {
                return "[Offline Mode] No files matching '" + query + "' found in Desktop, Documents, or Downloads, Boss.";
            }
            StringBuilder sb = new StringBuilder("[Offline File Search] Found " + found.size() + " file(s):\n");
            for (int i = 0; i < Math.min(5, found.size()); i++) {
                File f = found.get(i);
                sb.append(i + 1).append(". ").append(f.getName()).append(" -> ").append(f.getAbsolutePath()).append("\n");
            }
            return sb.toString().trim();
        }

        // 5. Encrypted MemoryVault recall/search offline
        String memReply = MemoryVault.getInstance().processNaturalLanguageMemory(raw);
        if (memReply != null && !memReply.isBlank()) {
            return memReply;
        }
        String keyword = extractLastKeyword(lower);
        if (keyword.length() >= 3 && (lower.contains("my ") || lower.contains("what is") || lower.contains("who is")
                || lower.contains("do you know") || lower.contains("ennoda"))) {
            Map<String, String> hits = MemoryVault.getInstance().search(keyword);
            if (!hits.isEmpty()) {
                List<String> lines = new ArrayList<>();
                for (Map.Entry<String, String> e : hits.entrySet()) {
                    lines.add(e.getKey() + ": " + e.getValue());
                }
                return "[Offline Memory Recall]\n" + String.join("\n", lines);
            }
        }

        // 6. System telemetry / open apps / battery offline if phrasing missed ChatEngine priority
        if (actions != null) {
            if (lower.contains("battery") || lower.contains("charge") || lower.contains("charging")) {
                return "Boss, " + actions.getBatteryStatus();
            }
            if (lower.contains("storage") || lower.contains("disk") || lower.contains("space")) {
                return actions.getDiskStatus();
            }
            if (lower.contains("system info") || lower.contains("cpu") || lower.contains("ram")) {
                return actions.getSystemInfo();
            }
        }

        // 7. Pure-Java Arithmetic / Calculator offline (handles "25 * 4", "150 + 250", etc.)
        Double mathVal = tryEvaluateArithmetic(raw);
        if (mathVal != null) {
            if (Math.abs(mathVal - Math.rint(mathVal)) < 1e-9) {
                return "Answer: " + Math.round(mathVal) + " (computed offline, Boss).";
            }
            return String.format(Locale.ENGLISH, "Answer: %.4f (computed offline, Boss).", mathVal);
        }

        // 8. Low-confidence intents.csv reply if available and not fallback/joke error
        if (engineResult != null && engineResult.reply != null && !engineResult.reply.isBlank()
                && !"fallback".equals(engineResult.intent)
                && !engineResult.reply.contains("didn't understand")) {
            return engineResult.reply;
        }

        // 9. Clean offline status explanation
        boolean rateLimited = aiError != null && aiError.getMessage() != null && aiError.getMessage().contains("429");
        if (rateLimited) {
            return "[Offline / Local Fallback] Cloud AI rate limit reached right now, Boss — local OS, app, file, battery, math, and memory commands remain available immediately.";
        }
        return "[Offline Mode] Network/data illa Boss (cloud AI unreachable), so live web/AI Q&A ippo answer panna mudiyala. "
                + "Aana local commands ellam work aagum: open apps/Chrome, battery/disk/system status, reminders, file search, calculator math, MemoryVault recall, screenshot, lock/sleep. "
                + "Internet vandha udane cloud AI automatic-aa resume aagum.";
    }

    private static String detectProfileHint(String lower) {
        if (lower.contains("thala") || lower.contains("professional") || lower.contains("dheena") || lower.contains("work")) {
            return "thala";
        }
        if (lower.contains("safehire") || lower.contains("project")) {
            return "safehire";
        }
        if (lower.contains("peral")) return "peral";
        if (lower.contains("mallika") || lower.contains("mom")) return "mallika";
        if (lower.contains("pavithra") || lower.contains("friend") || lower.contains("private")) return "pavithra";
        return "alone";
    }

    private static String extractLastKeyword(String lower) {
        String clean = lower.replaceAll("[^a-z0-9\\s]", " ").trim();
        if (clean.isEmpty()) return "";
        String[] parts = clean.split("\\s+");
        for (int i = parts.length - 1; i >= 0; i--) {
            String w = parts[i];
            if (!List.of("what", "is", "my", "the", "where", "find", "search", "file", "files", "enna", "ennoda", "irukku").contains(w)) {
                return w;
            }
        }
        return parts[parts.length - 1];
    }

    /** Safely evaluates simple arithmetic expressions with +, -, *, /, %, and parentheses. */
    public static Double tryEvaluateArithmetic(String input) {
        if (input == null) return null;
        Matcher m = ARITHMETIC_PATTERN.matcher(input.trim());
        if (!m.matches()) return null;
        String expr = m.group(1).replaceAll("\\s+", "");
        if (!expr.matches(".*[+*/%-].*") || !expr.matches(".*\\d.*")) return null;
        if (expr.matches("^-?\\d+(?:\\.\\d+)?$")) return null; // bare number, not an expression
        try {
            ExprParser parser = new ExprParser(expr);
            double res = parser.parseExpression();
            if (parser.pos != expr.length() || Double.isNaN(res) || Double.isInfinite(res)) return null;
            return res;
        } catch (Exception e) {
            return null;
        }
    }

    private static final class ExprParser {
        final String s;
        int pos = 0;

        ExprParser(String s) {
            this.s = s;
        }

        double parseExpression() {
            double x = parseTerm();
            while (pos < s.length()) {
                char op = s.charAt(pos);
                if (op == '+' || op == '-') {
                    pos++;
                    double rhs = parseTerm();
                    x = (op == '+') ? x + rhs : x - rhs;
                } else {
                    break;
                }
            }
            return x;
        }

        double parseTerm() {
            double x = parseFactor();
            while (pos < s.length()) {
                char op = s.charAt(pos);
                if (op == '*' || op == '/' || op == '%') {
                    pos++;
                    double rhs = parseFactor();
                    if (op == '*') x *= rhs;
                    else if (op == '/') {
                        if (rhs == 0) throw new ArithmeticException("div by zero");
                        x /= rhs;
                    } else {
                        if (rhs == 0) throw new ArithmeticException("mod by zero");
                        x %= rhs;
                    }
                } else {
                    break;
                }
            }
            return x;
        }

        double parseFactor() {
            if (pos < s.length() && s.charAt(pos) == '+') {
                pos++;
                return parseFactor();
            }
            if (pos < s.length() && s.charAt(pos) == '-') {
                pos++;
                return -parseFactor();
            }
            if (pos < s.length() && s.charAt(pos) == '(') {
                pos++;
                double x = parseExpression();
                if (pos >= s.length() || s.charAt(pos) != ')') {
                    throw new IllegalArgumentException("Missing ')'");
                }
                pos++;
                return x;
            }
            int start = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
                pos++;
            }
            if (start == pos) throw new IllegalArgumentException("Unexpected char");
            return Double.parseDouble(s.substring(start, pos));
        }
    }
}
