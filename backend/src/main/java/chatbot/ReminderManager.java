package chatbot;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ReminderManager - Voice Alarms & Scheduled Reminders
 * Speaks on laptop + sends Telegram notification when due.
 */
public class ReminderManager {

    private static final ReminderManager INSTANCE = new ReminderManager();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "Jarvis-Reminder");
        t.setDaemon(true);
        return t;
    });

    private final Map<Long, ScheduledFuture<?>> activeReminders = new ConcurrentHashMap<>();
    private final Map<Long, String> reminderTasks = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);

    // Optional: reference to TelegramBot for notifications
    private volatile TelegramBot telegramBot;

    private ReminderManager() {}

    public static ReminderManager getInstance() {
        return INSTANCE;
    }

    private volatile Clock clock = Clock.systemDefaultZone();
    private volatile chatbot.system.SystemActions actions = new chatbot.system.RealSystemActions();

    public void setSystemActions(chatbot.system.SystemActions actions) {
        this.actions = java.util.Objects.requireNonNull(actions, "actions must not be null");
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    public void setTelegramBot(TelegramBot bot) {
        this.telegramBot = bot;
    }

    /**
     * Try to parse and schedule a reminder from natural language.
     * Returns a confirmation message if successful, otherwise null.
     */
    public String trySchedule(String message) {
        if (message == null || message.isBlank()) return null;
        String lower = message.toLowerCase().trim();

        // Must contain remind / reminder / alarm keywords
        if (!(lower.contains("remind") || lower.contains("reminder") || lower.contains("alarm") 
                || lower.contains("notify me") || lower.contains("alert me"))) {
            return null;
        }

        // ========== PATTERN 1: "in X minutes/hours" ==========
        Pattern relative = Pattern.compile(
                "(?:remind me|set (?:a )?reminder|set (?:an )?alarm|notify me|alert me)\\s+" +
                "(?:in\\s+)?(\\d+)\\s*(minutes|minute|mins|min|hours|hour|hrs|hr|seconds|second|secs|sec)?\\s*" +
                "(?:to\\s+|for\\s+|about\\s+)?(.+)?",
                Pattern.CASE_INSENSITIVE);

        Matcher m1 = relative.matcher(message);
        if (m1.find()) {
            int amount = Integer.parseInt(m1.group(1));
            String unit = m1.group(2) != null ? m1.group(2).toLowerCase() : "minutes";
            String task = m1.group(3) != null ? m1.group(3).replaceAll("^(?i)(?:to|for|about)\\s+", "").trim() : "Reminder";

            long delaySeconds = toSeconds(amount, unit);
            if (delaySeconds <= 0) delaySeconds = 60;

            return scheduleReminder(delaySeconds, task);
        }

        // ========== PATTERN 2: "at 5 PM" / "at 17:30" ==========
        Pattern absolute = Pattern.compile(
                "(?:remind me|set (?:a )?reminder|set (?:an )?alarm)\\s+" +
                "(?:at\\s+|for\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s*" +
                "(?:to\\s+|for\\s+|about\\s+)?(.+)?",
                Pattern.CASE_INSENSITIVE);

        Matcher m2 = absolute.matcher(message);
        if (m2.find()) {
            int hour = Integer.parseInt(m2.group(1));
            int minute = m2.group(2) != null ? Integer.parseInt(m2.group(2)) : 0;
            String ampm = m2.group(3) != null ? m2.group(3).toLowerCase() : null;
            String task = m2.group(4) != null ? m2.group(4).replaceAll("^(?i)(?:to|for|about)\\s+", "").trim() : "Reminder";

            if (ampm != null) {
                if (ampm.equals("pm") && hour < 12) hour += 12;
                if (ampm.equals("am") && hour == 12) hour = 0;
            }

            long delaySeconds = secondsUntil(hour, minute);
            if (delaySeconds <= 0) {
                return "That time has already passed today, Sir. Please give a future time.";
            }

            return scheduleReminder(delaySeconds, task);
        }

        // ========== PATTERN 4: Tanglish "10 nimisham la ... remind pannu" ==========
        Pattern tanglish = Pattern.compile("(\\d+)\\s*(?:nimisham|nimisam|minutes?|mins?)\\s*(?:la)?\\s*(.+?)\\s*remind\\s*(?:pannu|sei)?", Pattern.CASE_INSENSITIVE);
        Matcher m4 = tanglish.matcher(message);
        if (m4.find()) {
            int amount = Integer.parseInt(m4.group(1));
            String task = m4.group(2).trim();
            long delaySeconds = amount * 60L;
            if (delaySeconds <= 0) delaySeconds = 60;
            return scheduleReminder(delaySeconds, task.isEmpty() ? "Reminder" : task);
        }

        // ========== PATTERN 3: Simple "remind me to ..." (default 5 min) ==========
        if (lower.startsWith("remind me to ") || lower.startsWith("remind me ")) {
            String task = message.replaceAll("(?i)^remind me (?:to\\s+)?", "").trim();
            if (!task.isBlank()) {
                return scheduleReminder(5 * 60, task); // default 5 minutes
            }
        }

        return null;
    }

    private String scheduleReminder(long delaySeconds, String task) {
        long id = nextId.getAndIncrement();
        String cleanTask = task.replaceAll("[\"']", "").trim();
        if (cleanTask.isBlank()) cleanTask = "Reminder";

        final String finalTask = cleanTask;
        reminderTasks.put(id, finalTask);

        ScheduledFuture<?> future = scheduler.schedule(() -> {
            triggerReminder(finalTask);
            activeReminders.remove(id);
            reminderTasks.remove(id);
        }, delaySeconds, TimeUnit.SECONDS);

        activeReminders.put(id, future);

        String timeDesc = formatDuration(delaySeconds);
        System.out.println("[Reminder] Scheduled #" + id + " in " + timeDesc + " -> " + finalTask);

        return "Understood, Sir. I will remind you in " + timeDesc + " to: " + finalTask;
    }

    private void triggerReminder(String task) {
        System.out.println("[Reminder] Triggering: " + task);

        // 1. Speak on laptop
        try {
            String spoken = "Sir, this is your reminder. " + task;
            actions.speak(spoken);
        } catch (Exception e) {
            System.err.println("[Reminder] Speak failed: " + e.getMessage());
        }

        // 2. Send Telegram notification (if available)
        try {
            if (telegramBot != null) {
                telegramBot.sendReminderToLastUser("[REMINDER] *Reminder*\n\n" + task);
            }
        } catch (Exception e) {
            System.err.println("[Reminder] Telegram notify failed: " + e.getMessage());
        }
    }

    public String listReminders() {
        if (activeReminders.isEmpty()) {
            return "You have no active reminders, Sir.";
        }
        StringBuilder sb = new StringBuilder("You have " + activeReminders.size() + " active reminder(s), Sir:\n");
        for (Map.Entry<Long, String> e : reminderTasks.entrySet()) {
            sb.append("• ").append(e.getValue()).append("\n");
        }
        return sb.toString().trim();
    }

    public int getActiveCount() {
        return activeReminders.size();
    }

    public String cancelRemindersSmart(boolean confirmAll) {
        int count = activeReminders.size();
        if (count == 0) {
            return "You have no active reminders, Boss.";
        }
        if (count == 1) {
            java.util.Map.Entry<Long, String> entry = reminderTasks.entrySet().iterator().next();
            String task = entry.getValue();
            cancelAll();
            return "Cancelled reminder: '" + task + "', Boss.";
        }
        if (confirmAll) {
            cancelAll();
            return "Cancelled all " + count + " reminders, Boss.";
        }
        return "You have " + count + " active reminders, Boss. Cancel all reminders? Say 'confirm' to proceed.";
    }

    public String cancelAll() {
        int count = activeReminders.size();
        for (ScheduledFuture<?> f : activeReminders.values()) {
            f.cancel(false);
        }
        activeReminders.clear();
        reminderTasks.clear();
        return "Cancelled " + count + " reminder(s), Sir.";
    }

    public String addRelativeReminder(int minutes, String task) {
        long delaySeconds = minutes * 60L;
        if (delaySeconds <= 0) delaySeconds = 60;
        return scheduleReminder(delaySeconds, task);
    }

    public String addTimedReminder(String timeStr, String task) {
        if (timeStr == null || timeStr.isBlank()) return addRelativeReminder(10, task);
        try {
            String clean = timeStr.trim().toLowerCase();
            int hour = 0;
            int minute = 0;
            boolean isPm = clean.contains("pm");
            boolean isAm = clean.contains("am");
            clean = clean.replaceAll("[^0-9:]", "");
            if (clean.contains(":")) {
                String[] parts = clean.split(":");
                hour = Integer.parseInt(parts[0]);
                minute = Integer.parseInt(parts[1]);
            } else {
                hour = Integer.parseInt(clean);
            }
            if (isPm && hour < 12) hour += 12;
            if (isAm && hour == 12) hour = 0;

            long delaySeconds = secondsUntil(hour, minute);
            return scheduleReminder(delaySeconds, task);
        } catch (Exception e) {
            return addRelativeReminder(10, task);
        }
    }

    public String getPendingSummary() {
        if (activeReminders.isEmpty()) {
            return "No pending reminders.";
        }
        return listReminders();
    }

    // ========== HELPERS ==========
    private long toSeconds(int amount, String unit) {
        if (unit.startsWith("sec")) return amount;
        if (unit.startsWith("min")) return amount * 60L;
        if (unit.startsWith("hour") || unit.startsWith("hr")) return amount * 3600L;
        return amount * 60L; // default minutes
    }

    private long secondsUntil(int hour, int minute) {
        LocalDateTime now = LocalDateTime.now(this.clock);
        LocalDateTime target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        if (target.isBefore(now) || target.isEqual(now)) {
            target = target.plusDays(1);
        }
        return java.time.Duration.between(now, target).getSeconds();
    }

    private String formatDuration(long seconds) {
        if (seconds < 60) return seconds + " seconds";
        if (seconds < 3600) {
            long mins = seconds / 60;
            return mins + (mins == 1 ? " minute" : " minutes");
        }
        long hours = seconds / 3600;
        long mins = (seconds % 3600) / 60;
        if (mins == 0) return hours + (hours == 1 ? " hour" : " hours");
        return hours + " hour(s) and " + mins + " minute(s)";
    }
}
