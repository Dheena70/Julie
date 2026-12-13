package chatbot;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * SecurityGuard provides intelligent permission boundaries, threat detection,
 * action sandboxing, and Human-in-the-Loop approval workflows for Jarvis OS automation.
 */
public class SecurityGuard {

    public enum RiskLevel {
        SAFE,
        MEDIUM,
        HIGH_DESTRUCTIVE
    }

    public static class PendingAction {
        public final String token;
        public final String actionType;
        public final String parameter;
        public final String description;
        public final RiskLevel riskLevel;
        public final long timestamp;
        public final String sessionId;

        public PendingAction(String token, String actionType, String parameter, String description, RiskLevel riskLevel) {
            this(token, actionType, parameter, description, riskLevel, null);
        }

        public PendingAction(String token, String actionType, String parameter, String description, RiskLevel riskLevel, String sessionId) {
            this.token = token;
            this.actionType = actionType;
            this.parameter = parameter;
            this.description = description;
            this.riskLevel = riskLevel;
            this.timestamp = SecurityGuard.getInstance().clock.millis();
            this.sessionId = sessionId;
        }

        public boolean isExpired() {
            // Expires in 60 seconds if not approved by user
            return SecurityGuard.getInstance().clock.millis() - timestamp > 300_000L;
        }
    }

    public static class SecurityAssessment {
        public final RiskLevel riskLevel;
        public final boolean allowedImmediately;
        public final String reason;
        public final String approvalToken;

        public SecurityAssessment(RiskLevel riskLevel, boolean allowedImmediately, String reason, String approvalToken) {
            this.riskLevel = riskLevel;
            this.allowedImmediately = allowedImmediately;
            this.reason = reason;
            this.approvalToken = approvalToken;
        }
    }

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // Strict allowlist for read-only PowerShell queries that do not modify state or invoke external code
    private static final Pattern SAFE_READONLY_POWERSHELL = Pattern.compile(
        "^\\s*(Get-Date|Get-Process(?:\\s+-[a-zA-Z]+\\s+[a-zA-Z0-9_-]+|\\s+[a-zA-Z0-9_-]+)?|Get-Service(?:\\s+[a-zA-Z0-9_-]+)?|Get-Volume|Get-Disk|Get-Location|Get-Host|Get-Uptime|Get-Clipboard|\\[System\\.DateTime\\]::Now|\\[System\\.TimeZoneInfo\\]::Local)(\\s*\\|\\s*(Select-Object|Format-Table|Format-List|Out-String)(?:\\s+[a-zA-Z0-9_,\\s-]+)?)?\\s*$",
        Pattern.CASE_INSENSITIVE
    );

    public static boolean isSafeReadOnlyShell(String script) {
        if (script == null || script.isBlank()) return false;
        String trimmed = script.trim();
        // Reject dangerous characters that could chain commands, write to disk, or invoke code blocks
        if (trimmed.contains(";") || trimmed.contains("&") || trimmed.contains(">")
                || trimmed.contains("<") || trimmed.contains("`") || trimmed.contains("$(")
                || trimmed.contains("{") || trimmed.contains("}") || trimmed.contains("\n") || trimmed.contains("\r")) {
            return false;
        }
        return SAFE_READONLY_POWERSHELL.matcher(trimmed).matches();
    }

    private static final SecurityGuard INSTANCE = new SecurityGuard();
    public static SecurityGuard getInstance() { return INSTANCE; }

    private volatile Clock clock = Clock.systemDefaultZone();

    public Clock getClock() {
        return clock;
    }

    public void setClock(Clock clock) {
        this.clock = (clock != null) ? clock : Clock.systemDefaultZone();
    }

    private final Map<String, PendingAction> pendingActions = new ConcurrentHashMap<>();
    private final List<String> auditLogs = Collections.synchronizedList(new ArrayList<>());
    private final SecureRandom random = new SecureRandom();

    private SecurityGuard() {
        logAudit("SecurityGuard initialized with Zero-Trust Human-in-the-Loop sandbox.");
    }

    /**
     * Evaluates the risk of an intended action.
     * Returns whether the action is safe to run immediately or requires user approval.
     */
    public SecurityAssessment assessAction(String actionType, String param) {
        return assessAction(actionType, param, null);
    }

    public SecurityAssessment assessAction(String actionType, String param, String sessionId) {
        if (actionType == null) {
            return new SecurityAssessment(RiskLevel.SAFE, true, "No action type", null);
        }

        String type = actionType.trim().toLowerCase();
        String p = param != null ? param.trim() : "";

        // 1. PowerShell / shell: DEFAULT DENY with strict read-only allowlist
        if ("powershell".equals(type) || "shell".equals(type)) {
            if (isSafeReadOnlyShell(p)) {
                logAudit("Allowed safe read-only shell command: " + p);
                return new SecurityAssessment(RiskLevel.SAFE, true, "Safe read-only shell query", null);
            }
            // DEFAULT DENY: Any non-allowlisted PowerShell command requires human approval!
            String token = generateToken();
            String desc = "PowerShell command requires human approval: " + p;
            pendingActions.put(token, new PendingAction(token, type, p, desc, RiskLevel.HIGH_DESTRUCTIVE, sessionId));
            logAudit("BLOCKED / HELD FOR APPROVAL: " + desc + " [Token: " + token + "]");
            return new SecurityAssessment(RiskLevel.HIGH_DESTRUCTIVE, false, desc, token);
        }

        if ("delete_file".equals(type) || "delete_folder".equals(type) || "format".equals(type) || "save_contact".equals(type) || "remove_contact".equals(type)
                || "shutdown".equals(type) || "restart".equals(type)
                || "sleep".equals(type) || "sleep_system".equals(type)
                || "send_whatsapp".equals(type) || "hotkey".equals(type)
                || "close_all".equals(type) || "lock_workstation".equals(type)
                || "open_private_chrome_profile".equals(type)
                || "submit_browser_form".equals(type)
                || "click_browser_submit".equals(type)
                || "executeVideoEdit".equals(type) || "video_edit".equals(type)) {
            String token = generateToken();
            String desc = "File or directory deletion request on target: " + p;
            pendingActions.put(token, new PendingAction(token, type, p, desc, RiskLevel.HIGH_DESTRUCTIVE, sessionId));
            logAudit("HELD FOR APPROVAL: " + desc + " [Token: " + token + "]");
            return new SecurityAssessment(RiskLevel.HIGH_DESTRUCTIVE, false, desc, token);
        }

        // 2. Medium risk actions (open/close apps, radios, create folders)
        if ("close_app".equals(type)) {
            String target = p.toLowerCase();
            if (target.contains("explorer") || target.contains("system") || target.contains("svchost") || target.contains("antigravity")
                    || target.equals("all") || target.equals("all apps") || target.equals("ella apps") || target.contains("close all")) {
                String token = generateToken();
                String desc = "Attempted closure of core or IDE process: " + p;
                pendingActions.put(token, new PendingAction(token, type, p, desc, RiskLevel.HIGH_DESTRUCTIVE, sessionId));
                logAudit("HELD FOR APPROVAL: " + desc);
                return new SecurityAssessment(RiskLevel.HIGH_DESTRUCTIVE, false, desc, token);
            }
            logAudit("Allowed medium action: close_app -> " + p);
            return new SecurityAssessment(RiskLevel.MEDIUM, true, "Standard app close", null);
        }

        if ("create_folder".equals(type) || "create_note".equals(type) || "toggle_wifi".equals(type) || "toggle_bluetooth".equals(type)) {
            logAudit("Allowed medium action: " + type + " -> " + p);
            return new SecurityAssessment(RiskLevel.MEDIUM, true, "Standard utility action", null);
        }

        // 3. Safe actions (Read-only, Spotify, YouTube, Volume, Battery, Screenshot, 3D, Image Gen)
        logAudit("Allowed safe action: " + type + (p.isEmpty() ? "" : " [" + p + "]"));
        return new SecurityAssessment(RiskLevel.SAFE, true, "Safe read-only or authorized entertainment action", null);
    }

    /**
     * Approves and returns a pending high-risk action for execution.
     */
    public PendingAction approveAction(String token) {
        return approveAction(token, null);
    }

    public PendingAction approveAction(String token, String callerSessionId) {
        if (token == null || token.isBlank()) return null;
        String trimmed = token.trim();
        PendingAction action = pendingActions.get(trimmed);
        if (action == null || action.isExpired()) {
            pendingActions.remove(trimmed);
            logAudit("Action approval rejected or expired for token: " + token);
            return null;
        }
        if (callerSessionId != null && action.sessionId != null && !action.sessionId.equals(callerSessionId)) {
            logAudit("Action approval rejected due to session mismatch [actionSession=" + action.sessionId + ", callerSession=" + callerSessionId + "] for token: " + token);
            return null;
        }
        pendingActions.remove(trimmed);
        logAudit("HUMAN APPROVED ACTION: " + action.description);
        return action;
    }

    /**
     * Cancels / rejects a pending action.
     */
    public boolean rejectAction(String token) {
        return rejectAction(token, null);
    }

    public boolean rejectAction(String token, String callerSessionId) {
        if (token == null) return false;
        String trimmed = token.trim();
        PendingAction action = pendingActions.get(trimmed);
        if (action == null) return false;
        if (callerSessionId != null && action.sessionId != null && !action.sessionId.equals(callerSessionId)) {
            logAudit("Action rejection blocked due to session mismatch [actionSession=" + action.sessionId + ", callerSession=" + callerSessionId + "] for token: " + token);
            return false;
        }
        pendingActions.remove(trimmed);
        logAudit("HUMAN REJECTED ACTION: " + action.description);
        return true;
    }

    public void resetForTest() {
        pendingActions.clear();
        synchronized (auditLogs) {
            auditLogs.clear();
        }
    }

    public List<PendingAction> getPendingActions() {
        cleanExpiredActions();
        return new ArrayList<>(pendingActions.values());
    }

    public List<String> getRecentAuditLogs(int count) {
        synchronized (auditLogs) {
            int size = auditLogs.size();
            int from = Math.max(0, size - count);
            return new ArrayList<>(auditLogs.subList(from, size));
        }
    }

    private void cleanExpiredActions() {
        pendingActions.entrySet().removeIf(e -> e.getValue().isExpired());
    }

    private String generateToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        StringBuilder sb = new StringBuilder("sec_");
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private volatile File auditLogFile = new File("security_audit.log");

    public void setAuditLogFile(File file) {
        this.auditLogFile = file != null ? file : new File("security_audit.log");
    }

    public File getAuditLogFile() {
        return this.auditLogFile;
    }

    public void logAudit(String message) {
        String safe = chatbot.system.SecretFilter.mask(message);
        String entry = "[" + LocalDateTime.now(clock).format(TIME_FMT) + "] " + safe;
        auditLogs.add(entry);
        if (auditLogs.size() > 500) {
            auditLogs.remove(0);
        }
        try {
            File logFile = getAuditLogFile();
            File parent = logFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (PrintWriter out = new PrintWriter(new FileWriter(logFile, true))) {
                out.println(entry);
            }
        } catch (Exception ignored) {}
    }
}
