package chatbot;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ProactiveManager - Autonomous Iron Man proactive engine for Jarvis.
 * Speaks first when useful: startup greeting, time-based check-ins, late-night care,
 * charger connect/disconnect, and low battery guardian alerts.
 */
public class ProactiveManager {

    private static final ProactiveManager INSTANCE = new ProactiveManager();
    public static ProactiveManager getInstance() { return INSTANCE; }

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "Jarvis-Proactive-Manager");
                t.setDaemon(true);
                return t;
            });

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean enabled = true;

    // Cooldown trackers (milliseconds)
    private final AtomicLong lastMorningGreeting = new AtomicLong(0);
    private final AtomicLong lastMorningBriefing = new AtomicLong(0);
    private final AtomicLong lastLateNightRemark = new AtomicLong(0);
    private final AtomicLong lastBatteryWarning = new AtomicLong(0);

    private volatile Clock clock = Clock.systemDefaultZone();
    private volatile chatbot.system.SystemActions actions = new chatbot.system.RealSystemActions();

    public void setSystemActions(chatbot.system.SystemActions actions) {
        this.actions = java.util.Objects.requireNonNull(actions, "actions must not be null");
    }

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        this.sessionStartTime.set(this.clock.millis());
    }

    public Clock getClock() {
        return this.clock;
    }

    // Continuous work session tracking
    private final AtomicLong sessionStartTime = new AtomicLong(System.currentTimeMillis());
    private final AtomicLong lastBreakAlertTime = new AtomicLong(0);
    private static final long BREAK_REMINDER_COOLDOWN = 60 * 60 * 1000L; // 60 minutes

    private static final long MORNING_COOLDOWN    = 20 * 60 * 60 * 1000L; // 20 hours
    private static final long BRIEFING_COOLDOWN   = 20 * 60 * 60 * 1000L; // 20 hours
    private static final long LATE_NIGHT_COOLDOWN = 3 * 60 * 60 * 1000L;  // 3 hours
    private static final long BATTERY_COOLDOWN   = 25 * 60 * 1000L;       // 25 minutes

    // Charger status tracking
    private int lastBatteryPercent = -1;
    private boolean lastCharging = false;
    private boolean fullBatteryNotified = false;

    // Daily health and routine date trackers (e.g. "2026-10-12")
    private volatile String lastBreakfastDate = "";
    private volatile String lastLunchDate = "";
    private volatile String lastDinnerDate = "";
    private volatile String lastMorningWishDate = "";
    private volatile String lastEveningWishDate = "";
    private volatile String lastLateNightCareDate = "";
    private final AtomicLong lastLateNightCareTime = new AtomicLong(0);
    private static final long LATE_NIGHT_CARE_COOLDOWN = 8 * 60 * 60 * 1000L; // 8 hours (once per night)
    private static volatile java.nio.file.Path lateNightStateFile =
            java.nio.file.Paths.get("temp", "latenight_last_alert.txt");

    // Hydration tracker (exact clock-hour :00 schedule across 24 hours, persisted across restarts)
    private final Object hydrationLock = new Object();
    private final AtomicLong lastHydrationAlertTime = new AtomicLong(0);
    private volatile String lastHydrationHourKey = "";
    private static final long HYDRATION_COOLDOWN = 60 * 60 * 1000L; // 60 minutes (nominal hourly period)
    private static final long HYDRATION_GLITCH_FLOOR_MS = 2 * 60 * 1000L; // Prevent double fire on minor clock jitter
    private static volatile java.nio.file.Path hydrationStateFile =
            java.nio.file.Paths.get("temp", "hydration_last_alert.txt");

    public static long getHydrationCooldownMs() {
        return HYDRATION_COOLDOWN;
    }

    static void setHydrationStateFileForTest(java.nio.file.Path p) {
        hydrationStateFile = p;
    }

    static void resetHydrationStateForTest() {
        INSTANCE.lastHydrationAlertTime.set(0);
        INSTANCE.lastHydrationHourKey = "";
        INSTANCE.lastMorningWishDate = "";
        INSTANCE.lastBreakfastDate = "";
        INSTANCE.lastLunchDate = "";
        INSTANCE.lastEveningWishDate = "";
        INSTANCE.lastDinnerDate = "";
        INSTANCE.lastLateNightCareDate = "";
        INSTANCE.lastLateNightCareTime.set(0);
    }

    private void loadHydrationState() {
        if (Boolean.getBoolean("jarvis.test") && hydrationStateFile == null) return;
        try {
            if (hydrationStateFile != null && java.nio.file.Files.exists(hydrationStateFile)) {
                String raw = java.nio.file.Files.readString(hydrationStateFile).trim();
                if (!raw.isEmpty()) {
                    String[] parts = raw.split("\\|", 2);
                    long saved = Long.parseLong(parts[0].trim());
                    if (saved > 0) {
                        lastHydrationAlertTime.compareAndSet(0, saved);
                        if (parts.length == 2 && !parts[1].trim().isEmpty()) {
                            if (lastHydrationHourKey.isEmpty()) {
                                lastHydrationHourKey = parts[1].trim();
                            }
                        } else if (lastHydrationHourKey.isEmpty()) {
                            LocalDateTime savedDt = LocalDateTime.ofInstant(
                                    java.time.Instant.ofEpochMilli(saved), clock.getZone());
                            lastHydrationHourKey = formatHourKey(savedDt);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        try {
            if (lateNightStateFile != null && java.nio.file.Files.exists(lateNightStateFile)) {
                long savedNight = Long.parseLong(java.nio.file.Files.readString(lateNightStateFile).trim());
                if (savedNight > 0) {
                    lastLateNightCareTime.compareAndSet(0, savedNight);
                }
            }
        } catch (Exception ignored) {}
    }

    private static String formatHourKey(LocalDateTime dt) {
        return String.format("%s-%02d", dt.toLocalDate().toString(), dt.getHour());
    }

    private void saveLateNightState(long ts) {
        if (Boolean.getBoolean("jarvis.test") && lateNightStateFile == null) return;
        try {
            if (lateNightStateFile != null) {
                if (lateNightStateFile.getParent() != null) {
                    java.nio.file.Files.createDirectories(lateNightStateFile.getParent());
                }
                java.nio.file.Files.writeString(lateNightStateFile, String.valueOf(ts));
            }
        } catch (Exception ignored) {}
    }

    private void saveHydrationState(long ts, String hourKey) {
        if (Boolean.getBoolean("jarvis.test") && hydrationStateFile == null) return;
        try {
            if (hydrationStateFile != null) {
                if (hydrationStateFile.getParent() != null) {
                    java.nio.file.Files.createDirectories(hydrationStateFile.getParent());
                }
                java.nio.file.Files.writeString(hydrationStateFile, ts + "|" + hourKey);
            }
        } catch (Exception ignored) {}
    }

    private volatile TelegramBot telegramBot = null;

    public void setTelegramBot(TelegramBot bot) {
        this.telegramBot = bot;
    }


    private ProactiveManager() {}

    /** Start the proactive engine (called from ChatbotServer.main) */
    public synchronized void start() {
        if (running.get()) return;
        running.set(true);
        loadHydrationState();

        // 1. Initial startup greeting (after 2.5s delay so TTS audio device settles)
        scheduler.schedule(() -> {
            try {
                String battery = actions.getBatteryStatus();
                String greeting = buildStartupGreeting(battery);
                speakSafely(greeting);
                System.out.println("[Proactive] Startup greeting spoken.");
            } catch (Exception e) {
                System.err.println("[Proactive] Startup greeting error: " + e.getMessage());
            }
        }, 2500, TimeUnit.MILLISECONDS);

        // 2. Periodic monitor loop (every 15 seconds so exact :00 hour boundaries are never missed)
        scheduler.scheduleAtFixedRate(this::tick, 5, 15, TimeUnit.SECONDS);
        System.out.println("[Proactive] Jarvis proactive engine started.");
    }

    public synchronized void stop() {
        running.set(false);
        scheduler.shutdownNow();
        System.out.println("[Proactive] Manager stopped.");
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        System.out.println("[Proactive] Proactive mode set to: " + enabled);
    }

    public boolean isEnabled() {
        return enabled;
    }

    private void tick() {
        if (!enabled || !running.get()) return;

        try {
            checkHealthAndRoutineGuardian();
            checkMorningBriefing();
            checkTimeBasedRemarks();
            checkBatteryAndChargerGuardian();
            checkWorkSessionAndFatigue();
        } catch (Exception e) {
            System.err.println("[Proactive] Monitor tick error: " + e.getMessage());
        }
    }

    // ==================== DAILY MORNING BRIEFING ====================

    private void checkMorningBriefing() {
        LocalTime now = LocalTime.now(clock);
        int hour = now.getHour();
        long current = clock.millis();

        // Morning window: 7 AM – 11 AM
        if (hour >= 7 && hour < 11) {
            if (current - lastMorningBriefing.get() > BRIEFING_COOLDOWN) {
                lastMorningBriefing.set(current);
                deliverMorningBriefing();
            }
        }
    }

    public String deliverMorningBriefing() {
        return deliverExecutiveBriefing();
    }

    public String deliverExecutiveBriefing() {
        try {
            StringBuilder brief = new StringBuilder();
            brief.append("Vanakkam Boss, naan Julie. Here is your executive briefing. ");

            // Battery
            String battery = actions.getBatteryStatus();
            if (battery != null && !battery.isBlank()) {
                brief.append(battery).append(". ");
            }

            // Active context
            String activeWindow = actions.getActiveWindowTitle();
            if (activeWindow != null && !activeWindow.isBlank()) {
                brief.append("Active focus: ").append(activeWindow).append(". ");
            }

            // Pending reminders
            try {
                String reminders = ReminderManager.getInstance().getPendingSummary();
                if (reminders != null && !reminders.isBlank() && !reminders.toLowerCase().contains("no pending")) {
                    brief.append("Pending agenda: ").append(reminders.replace("\n", ", ")).append(". ");
                } else {
                    brief.append("No critical pending alerts. ");
                }
            } catch (Exception ignored) {}

            brief.append("Executive and health sentinel is armed and supervising. Ready when you are, Boss.");

            String fullBrief = brief.toString().trim();
            speakSafely(fullBrief);
            return fullBrief;
        } catch (Exception e) {
            System.err.println("[Proactive] Executive briefing failed: " + e.getMessage());
            return "Vanakkam Boss, naan Julie. All systems nominal. Ready when you are.";
        }
    }

    // ==================== TIME-BASED REMARKS ====================

    private void checkTimeBasedRemarks() {
        LocalTime now = LocalTime.now(clock);
        int hour = now.getHour();
        long current = clock.millis();

        // Morning greeting (6 AM - 11 AM)
        if (hour >= 6 && hour < 11) {
            if (current - lastMorningGreeting.get() > MORNING_COOLDOWN) {
                lastMorningGreeting.set(current);
                speakSafely("Good morning, Boss. All systems are nominal. Ready when you are.");
            }
        }

        // Late night care remark (12:00 AM - 5:00 AM)
        if (hour >= 0 && hour < 5) {
            if (current - lastLateNightRemark.get() > LATE_NIGHT_COOLDOWN) {
                lastLateNightRemark.set(current);
                speakSafely("Burning the midnight oil again, Sir? Remember to get some rest when you can.");
            }
        }
    }

    // ==================== AUTONOMOUS HEALTH & ROUTINE GUARDIAN ====================

    void checkHealthAndRoutineGuardianForTest() {
        checkHealthAndRoutineGuardian();
    }

    private boolean checkHourlyHydrationReminder(LocalDateTime nowDt, long currentMs) {
        if (nowDt.getMinute() != 0) {
            return false;
        }
        String hourKey = formatHourKey(nowDt);
        synchronized (hydrationLock) {
            loadHydrationState();
            if (hourKey.equals(lastHydrationHourKey)) {
                return false;
            }
            long prev = lastHydrationAlertTime.get();
            if (prev > 0 && currentMs >= prev && (currentMs - prev) < HYDRATION_GLITCH_FLOOR_MS) {
                return false;
            }
            lastHydrationHourKey = hourKey;
            lastHydrationAlertTime.set(currentMs);
            saveHydrationState(currentMs, hourKey);
        }
        String hourLabel = nowDt.format(
                java.time.format.DateTimeFormatter.ofPattern("h:00 a", java.util.Locale.ENGLISH));
        String voice = "Boss, " + hourLabel + " hydration check: please drink a glass of water.";
        String tele = "Boss, " + hourLabel + " hydration reminder: konjam thanni kudicheengala? Oru glass thanni kudichittu continue pannunga Boss.";
        dispatchHealthCare(voice, tele);
        return true;
    }

    private void checkHealthAndRoutineGuardian() {
        LocalDateTime nowDt = LocalDateTime.now(clock);
        int hour = nowDt.getHour();
        int minute = nowDt.getMinute();
        String today = nowDt.toLocalDate().toString();
        long currentMs = clock.millis();

        // Exact-hour hydration check runs first so top-of-hour (:00) is never skipped or duplicated
        if (checkHourlyHydrationReminder(nowDt, currentMs)) {
            return;
        }

        // 1. Morning Wish & Sleep Check (7:30 AM - 7:45 AM, well away from :00 hydration)
        if (hour == 7 && minute >= 30 && minute <= 45 && !today.equals(lastMorningWishDate)) {
            lastMorningWishDate = today;
            String voice = "Good morning, Boss! Did you sleep well last night? Please have a healthy breakfast.";
            String tele = "Good morning, Boss!\n"
                        + "Nethu night olunga thoonguneengala? Hope you are well rested.\n"
                        + "Kaalaila breakfast time-ku saapidunga Boss!\n"
                        + "System telemetry: All systems nominal.";
            dispatchHealthCare(voice, tele);
            return;
        }

        // 2. Breakfast Care Reminder (9:15 AM - 9:45 AM)
        if (hour == 9 && minute >= 15 && minute <= 45 && !today.equals(lastBreakfastDate)) {
            lastBreakfastDate = today;
            String voice = "Boss, did you have your breakfast? Please make sure to eat on time.";
            String tele = "Boss, breakfast saapteengala?\n"
                        + "Time-ku saapidunga, skip pannaatheenga Boss!";
            dispatchHealthCare(voice, tele);
            return;
        }

        // 3. Lunch Care Reminder (1:15 PM - 1:45 PM)
        if (hour == 13 && minute >= 15 && minute <= 45 && !today.equals(lastLunchDate)) {
            lastLunchDate = today;
            String voice = "Good afternoon, Boss. It is lunch time. Did you have your lunch?";
            String tele = "Good afternoon, Boss!\n"
                        + "Lunch saapteengala? Work-la busy-aa irunthaalum time-ku saapidunga Boss!";
            dispatchHealthCare(voice, tele);
            return;
        }

        // 4. Evening Refreshment & Eye Break (5:30 PM - 5:50 PM)
        if (hour == 17 && minute >= 30 && minute <= 50) {
            if (!today.equals(lastEveningWishDate)) {
                lastEveningWishDate = today;
                String voice = "Good evening, Boss. Take a quick refreshment break and relax your eyes.";
                String tele = "Good evening, Boss!\n"
                            + "Konjam break eduthu, screen-la irunthu kannukku rest kudunga Boss.";
                dispatchHealthCare(voice, tele);
                return;
            }
        }

        // 5. Dinner Care Reminder (8:30 PM - 8:50 PM)
        if (hour == 20 && minute >= 30 && minute <= 50) {
            if (!today.equals(lastDinnerDate)) {
                lastDinnerDate = today;
                String voice = "Good evening, Boss. Dinner time. Did you have your dinner?";
                String tele = "Boss, dinner saapteengala?\n"
                            + "Time-ku saapidunga Boss, night late-aa saapidaatheenga!";
                dispatchHealthCare(voice, tele);
                return;
            }
        }

        // 6. Late Night Sleep & Health Care (11:30 PM - 11:50 PM or 1:15 AM - 1:45 AM, max once per 8h night)
        if ((hour == 23 && minute >= 30 && minute <= 50) || (hour == 1 && minute >= 15 && minute <= 45)) {
            loadHydrationState();
            if (!today.equals(lastLateNightCareDate)
                    && (currentMs - lastLateNightCareTime.get() >= LATE_NIGHT_CARE_COOLDOWN)) {
                lastLateNightCareDate = today;
                lastLateNightCareTime.set(currentMs);
                saveLateNightState(currentMs);
                String voice = "Boss, it is late night. Your health and rest are top priority. Please get proper sleep.";
                String tele = "Boss, time romba late aagiduchu!\n"
                            + "Olunga thoongunga Boss. Continuous-aa muzhikkirathu udambukku nallathilla.";
                dispatchHealthCare(voice, tele);
                return;
            }
        }
    }

    private void dispatchHealthCare(String voiceText, String telegramText) {
        // 1. Speak on laptop if voice audio is enabled
        speakSafely(voiceText);

        // 2. Deliver proactive alert directly to Boss on Telegram
        if (telegramBot != null) {
            try {
                telegramBot.sendProactiveAlert(telegramText);
            } catch (Exception e) {
                System.err.println("[Proactive] Failed to dispatch health alert to Telegram: " + e.getMessage());
            }
        }
    }

    /**
     * Contextual conversational handler for Boss's health, routine, meal, water, and sleep questions.
     */
    public String getHealthAndRoutineStatus() {
        return getPersonalHealthCareResponse("health routine status");
    }

    public String getPersonalHealthCareResponse(String userMessage) {
        LocalTime now = LocalTime.now(clock);
        int hour = now.getHour();
        int minute = now.getMinute();
        String timeStr = String.format("%02d:%02d", hour, minute);

        String lower = userMessage.toLowerCase();

        // Check for overall health management, routine, or composite care query first
        boolean isComprehensive = lower.contains("health") || lower.contains("management")
                || lower.contains("wish") || lower.contains("routine") || lower.contains("gm")
                || (lower.contains("sapt") && lower.contains("thanni"))
                || (lower.contains("thoong") && lower.contains("thanni"))
                || (lower.contains("sapt") && lower.contains("thoong"));

        // Specific bedtime / going to sleep message
        if (lower.contains("thoonguran") || lower.contains("thoonguren") || lower.contains("thoonga poren")
                || lower.contains("padukka poren") || lower.contains("poi thoonguran") || lower.contains("sleep panna poren")
                || lower.equals("gn") || lower.equals("good night")) {
            return "Good night Boss! Nalla thoongunga, continuous 7-8 hours sound sleep ungal health-ku romba mukkiyam. Konjam thanni kudichittu ippove padunga Boss. Laptop matrum security-ai naan continuous-aa guard pannikkiren. Sweet dreams Sir!";
        }

        if (!isComprehensive) {
            // Specific food / eating question
            if (lower.contains("saaptiya") || lower.contains("sappitiya") || lower.contains("enna saapta")) {
                return "Boss, naan software assistant aanaalum, unga meal timings-la romba attentive-aa irukken. Neenga saapteengala Boss? Time-ku nalla saapidunga, thanni kudikka marakkaatheenga!";
            }

            // Specific water / hydration question
            if (lower.contains("thanni kudich") || lower.contains("water kudich")) {
                return "Boss, enakku water thevaippadadhu, aana neenga kandippa oru naalukku 3-4 litres thanni kudikkanum! Ippo konjam thanni kudicheengala Boss? Stay hydrated!";
            }

            // Specific sleep / rest question
            if (lower.contains("thoonguneengala") || lower.contains("thoonkuninkala") || lower.contains("thoongiya")) {
                return "Boss, naan ungal laptop matrum security-ai guard panna eppovum awake-aa irukken. Aana ungallukku continuous 7-8 hours sound sleep romba mukkiyam. Neenga olunga thoonguneengala Boss?";
            }
        }

        // Comprehensive Health & Routine response
        StringBuilder sb = new StringBuilder();
        if (hour >= 23 || hour < 5) {
            sb.append("En melathan thappu Boss, unga health matrum daily routine-la innum munnaadiye proactive-aa care eduthukittirukanum.\n\n");
            sb.append("Ippo time ").append(timeStr).append(" aachu Boss! Neenga dinner saapteengala? Konjam thanni kudichittu ippove thoonga ponga Boss. Udambu romba mukkiyam, midnight-la continuous-aa muzhichittu iruntha health affect aagum!\n\n");
            sb.append("Ungallukaaga Autonomous Health & Routine Guardian-ai ippo fully activate pannitten Boss:\n");
            sb.append("1. Morning Routine (7:30 AM): Good Morning wish, nethu night olunga thoonguneengalannu care check, & breakfast alert\n");
            sb.append("2. Afternoon Routine (1:30 PM): Good Afternoon wish & Lunch check\n");
            sb.append("3. Evening Routine (5:30 PM): Good Evening wish & Eye break / tea reminder\n");
            sb.append("4. Night Routine (9:00 PM): Dinner reminder & Good Night wish\n");
            sb.append("5. Hydration Guardian: Every 1 hour-ku thanni kudikka solli Telegram & voice alert\n");
            sb.append("6. Late Night Guardian: Midnight aanaal thoonga solli sleep care alert\n\n");
            sb.append("Ini time-ku ellathayum kavanikka naan irukken Boss. First ippo poi konjam thanni kudichittu paduthu thoongunga Boss!");
        } else if (hour >= 5 && hour < 12) {
            sb.append("Good morning Boss! Nethu night olunga thoonguneengala? Kaalaila breakfast saapteengala? Marakkaama thanni kudichittu unga day-ai start pannunga Boss. Ungal Health & Routine Guardian ippo active-aa irukku!");
        } else if (hour >= 12 && hour < 17) {
            sb.append("Good afternoon Boss! Lunch saapteengala? Marakkaama thanni nalla kudichittu continue pannunga Boss. Ungal Health Guardian continuous-aa monitor pannikkittu irukku.");
        } else {
            sb.append("Good evening Boss! Dinner saapteengala? Time-ku saapittu, thanni nalla kudichikonga. Health romba mukkiyam Boss!");
        }

        return sb.toString();
    }

    private void checkBatteryAndChargerGuardian() {
        try {
            String batteryStatus = actions.getBatteryStatus();
            if (batteryStatus == null) return;

            int percent = extractBatteryPercent(batteryStatus);
            String diag = batteryStatus;

            boolean charging = diag.toLowerCase().contains("online") 
                            || diag.toLowerCase().contains("charging");

            long now = clock.millis();

            // Low battery alert (<= 20% and discharging)
            if (percent > 0 && percent <= 20 && !charging) {
                if (now - lastBatteryWarning.get() > BATTERY_COOLDOWN) {
                    lastBatteryWarning.set(now);
                    speakSafely("Boss, power levels are down to " + percent 
                              + " percent. I strongly advise plugging in the adapter.");
                    System.out.println("[Proactive] Low battery alert spoken: " + percent + "%");
                }
            }

            // Charger connected alert
            if (charging && !lastCharging && lastBatteryPercent != -1) {
                speakSafely("Power restored, Sir. Battery is now charging.");
                System.out.println("[Proactive] Charger connected alert spoken.");
            }

            // Charger disconnected alert
            if (!charging && lastCharging && lastBatteryPercent != -1) {
                speakSafely("Charger disconnected. Running on battery power.");
                System.out.println("[Proactive] Charger disconnected alert spoken.");
            }

            // Full battery (100%) notification once per charge cycle
            if (!charging || percent <= 95) {
                fullBatteryNotified = false;
            } else if (percent == 100 && !fullBatteryNotified) {
                if (lastBatteryPercent == -1) {
                    fullBatteryNotified = true;
                } else if (lastBatteryPercent < 100 || !lastCharging) {
                    fullBatteryNotified = true;
                    speakSafely("Battery has reached 100 percent, Boss. You may unplug the charger.");
                    System.out.println("[Proactive] Full battery alert spoken: 100%");
                }
            }

            lastBatteryPercent = percent;
            lastCharging = charging;

        } catch (Exception e) {
            // Non-critical: battery monitor should never throw
        }
    }

    private String buildStartupGreeting(String batteryInfo) {
        int hour = LocalTime.now(clock).getHour();
        String timeGreeting;

        if (hour >= 5 && hour < 12) {
            timeGreeting = "Good morning, Boss! Julie online.";
        } else if (hour >= 12 && hour < 17) {
            timeGreeting = "Good afternoon, Boss! Julie online.";
        } else if (hour >= 17 && hour < 21) {
            timeGreeting = "Good evening, Boss! Julie online.";
        } else {
            timeGreeting = "Vanakkam Boss, naan Julie. At your service.";
        }

        int percent = extractBatteryPercent(batteryInfo);
        String batteryPart = "";
        if (percent > 0) {
            batteryPart = " Battery is at " + percent + " percent.";
        }

        return timeGreeting + " All systems nominal." + batteryPart;
    }

    private int extractBatteryPercent(String info) {
        if (info == null || info.toLowerCase().contains("unknown")) return -1;
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(?<!-)(\\d{1,3})\\s*%")
                    .matcher(info);
            if (m.find()) {
                int p = Integer.parseInt(m.group(1));
                return (p >= 0 && p <= 100) ? p : -1;
            }
        } catch (Exception ignored) {}
        return -1;
    }

    // ==================== WORK SESSION & FATIGUE GUARDIAN ====================

    private void checkWorkSessionAndFatigue() {
        long current = clock.millis();
        long activeDurationMs = current - sessionStartTime.get();

        // Check if user has been continuously working for over 60 minutes
        if (activeDurationMs >= 60 * 60 * 1000L) {
            if (current - lastBreakAlertTime.get() > BREAK_REMINDER_COOLDOWN) {
                lastBreakAlertTime.set(current);
                long minutes = activeDurationMs / (60 * 1000L);
                long hours = minutes / 60;
                long remMins = minutes % 60;
                String timeStr = hours > 0 ? hours + " hour(s) and " + remMins + " minutes" : minutes + " minutes";

                String activeWin = actions.getActiveWindowTitle();
                String remark = "Boss, you have been focused in your workspace for " + timeStr + ". Focused window: " + activeWin + ". May I suggest a brief eye break? Peak cognitive performance requires periodic rest.";
                speakSafely(remark);
            }
        }
    }

    public String getWorkSessionReport() {
        long current = clock.millis();
        long durationMs = current - sessionStartTime.get();
        long totalMins = durationMs / (60 * 1000L);
        long hours = totalMins / 60;
        long mins = totalMins % 60;
        String durStr = (hours > 0 ? hours + " hour(s) and " : "") + mins + " minute(s)";

        String activeWindow = actions.getActiveWindowTitle();
        String apps = actions.getOpenAppsSummary();
        String battery = actions.getBatteryStatus();

        StringBuilder sb = new StringBuilder();
        sb.append("Current Work Session Report, Sir:\n");
        sb.append("• Continuous Focus Time: ").append(durStr).append("\n");
        sb.append("• Active Window: ").append(activeWindow).append("\n");
        if (battery != null && !battery.isBlank()) {
            sb.append("• Hardware Power: ").append(battery).append("\n");
        }
        sb.append("\n").append(apps).append("\n\n");

        if (totalMins >= 60) {
            sb.append("Recommendation: High screen duration detected. A brief 20-second eye-focus break and hydration is recommended, Boss.");
        } else {
            sb.append("Recommendation: Focus endurance optimal. All telemetry nominal, Sir.");
        }
        return sb.toString();
    }

    private void speakSafely(String text) {
        try {
            System.out.println("[Proactive] Spoke: \"" + text + "\"");
            actions.speak(text);
        } catch (Exception e) {
            System.err.println("[Proactive] Speak failed: " + e.getMessage());
        }
    }
}
