package chatbot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry of all tools Jarvis can use.
 * We will keep adding tools here as we convert SystemController methods.
 */
public class ToolRegistry {

    private static final ToolRegistry INSTANCE = new ToolRegistry();
    private final Map<String, Tool> tools = new HashMap<>();
    private volatile boolean dryRun = Boolean.getBoolean("jarvis.dryRun");
    private static final ThreadLocal<String> ACTIVE_SESSION_ID = new ThreadLocal<>();

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    protected static SecurityGuard.SecurityAssessment assessWithSession(String actionType, String param) {
        return SecurityGuard.getInstance().assessAction(actionType, param, ACTIVE_SESSION_ID.get());
    }

    protected static String getCurrentSessionId() {
        String s = ACTIVE_SESSION_ID.get();
        return (s == null || s.isBlank()) ? "default" : s;
    }

    public String execute(String toolName, Map<String, String> args, String sessionId) {
        Tool tool = get(toolName);
        String maskedArgs = formatMaskedArgs(args);
        if (tool == null) {
            SecurityGuard.getInstance().logAudit(
                    "TOOL_CALL_UNKNOWN tool=" + toolName + " session=" + sessionId + " args=" + maskedArgs);
            return "ERROR: Unknown tool '" + toolName + "'";
        }
        if (dryRun) {
            SecurityGuard.getInstance().logAudit(
                    "TOOL_CALL_DRY_RUN tool=" + tool.name + " session=" + sessionId + " args=" + maskedArgs);
            return "[DRY RUN] Would execute tool '" + tool.name + "' with args " + maskedArgs;
        }
        ACTIVE_SESSION_ID.set(sessionId);
        try {
            String rawResult = tool.run(args != null ? args : Map.of());
            String maskedResult = chatbot.system.SecretFilter.mask(rawResult != null ? rawResult : "");
            String summary = maskedResult.length() > 200 ? maskedResult.substring(0, 200) + "..." : maskedResult;
            SecurityGuard.getInstance().logAudit(
                    "TOOL_CALL tool=" + tool.name + " session=" + sessionId
                            + " args=" + maskedArgs + " result=" + summary.replace('\n', ' ').replace('\r', ' '));
            return maskedResult;
        } finally {
            ACTIVE_SESSION_ID.remove();
        }
    }

    private static String formatMaskedArgs(Map<String, String> args) {
        if (args == null || args.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : args.entrySet()) {
            if (!first) sb.append(", ");
            first = false;
            String k = String.valueOf(e.getKey());
            String v = e.getValue() == null ? "" : e.getValue();
            if ("target".equalsIgnoreCase(k) || "phone".equalsIgnoreCase(k) || "recipient".equalsIgnoreCase(k)) {
                String digits = v.replaceAll("[^0-9]", "");
                v = digits.length() >= 7 ? ContactBook.maskPhone(v) : chatbot.system.SecretFilter.mask(v);
            } else {
                v = chatbot.system.SecretFilter.mask(v);
            }
            sb.append(k).append("=").append(v);
        }
        return sb.append("}").toString();
    }

    private ToolRegistry() {
        registerDefaultTools();
    }

    public static ToolRegistry getInstance() {
        return INSTANCE;
    }

    public void register(Tool tool) {
        tools.put(tool.name, tool);
    }

    public Tool get(String name) {
        return tools.get(name);
    }

    public List<Tool> getAll() {
        return new ArrayList<>(tools.values());
    }

    public boolean has(String name) {
        return tools.containsKey(name);
    }

    /** Register the expanded set of tools. */
    private void registerDefaultTools() {

        // 1. Open Application / Website
        register(new Tool(
            "open_app",
            "Launch an application or open a website on the user's Windows computer. For Chrome, optionally pass 'profile' (Alone=personal, Thala=professional, Safehire=project, Peral/Mallika=family).",
            """
            {
              "type": "object",
              "properties": {
                "app_name": {
                  "type": "string",
                  "description": "Name of the app or website (e.g. notepad, chrome, youtube, calculator, whatsapp)"
                },
                "profile": {
                  "type": "string",
                  "description": "Optional Chrome profile or role when opening Chrome (Alone/personal, Thala/professional, Safehire/project, Peral, Mallika)"
                }
              },
              "required": ["app_name"]
            }
            """,
            args -> {
                String appName = args.getOrDefault("app_name", "");
                String profile = args.getOrDefault("profile", "").trim();
                if ("chrome".equalsIgnoreCase(appName.trim()) || "google chrome".equalsIgnoreCase(appName.trim()) || !profile.isEmpty()) {
                    chatbot.system.ChromeProfileHelper.Resolution res =
                            chatbot.system.ChromeProfileHelper.resolveProfile(profile);
                    if (res.isPrivate()) {
                        SecurityGuard.SecurityAssessment assessment =
                                assessWithSession("open_private_chrome_profile", res.displayName() + "|");
                        if (!assessment.allowedImmediately) {
                            return "[CONFIRMATION REQUIRED] Profile '" + res.displayName()
                                    + "' is marked Private (Friend account) and requires explicit owner approval. Approve token: "
                                    + assessment.approvalToken;
                        }
                    }
                    if (!res.ok()) {
                        return res.message();
                    }
                    return chatbot.system.ChromeProfileHelper.launchChrome(profile, null);
                }
                return SystemController.launchApp(appName);
            }
        ));

        // 2. Close Application
        register(new Tool(
            "close_app",
            "Close a running application by name.",
            """
            {
              "type": "object",
              "properties": {
                "app_name": {
                  "type": "string",
                  "description": "Name of the application to close"
                }
              },
              "required": ["app_name"]
            }
            """,
            args -> {
                String app = args.getOrDefault("app_name", "");
                SecurityGuard.SecurityAssessment assessment =
                        assessWithSession("close_app", app);
                if (!assessment.allowedImmediately) {
                    return "[SECURITY ALERT] **[HUMAN-IN-THE-LOOP SECURITY ALERT]**\n"
                         + "Jarvis Security Guard has sandboxed this action:\n"
                         + "• Risk: " + assessment.riskLevel + "\n"
                         + "• Reason: " + assessment.reason + "\n\n"
                         + "To authorize this action, reply:\n"
                         + "-> `approve " + assessment.approvalToken + "`\n"
                         + "Or click Approve in the HUD. (Token expires in 60s)";
                }
                return SystemController.closeApp(app);
            }
        ));

        // 2b. Close All Applications
        register(new Tool(
            "close_all_apps",
            "Close all open user applications (Chrome, Spotify, Edge, etc.) while keeping the system alive.",
            """
            {
              "type": "object",
              "properties": {}
            }
            """,
            args -> {
                SecurityGuard.SecurityAssessment assessment = assessWithSession("close_all", "all");
                if (!assessment.allowedImmediately) {
                    return "[CONFIRMATION REQUIRED] Closing all applications requires approval ("
                            + assessment.reason + "). Ask the user to approve action token: " + assessment.approvalToken;
                }
                return SystemController.closeAllApps();
            }
        ));

        // 3. Take Screenshot
        register(new Tool(
            "take_screenshot",
            "Capture a screenshot of the current screen and save it to the Desktop.",
            """
            {
              "type": "object",
              "properties": {
                "label": {
                  "type": "string",
                  "description": "Optional name/label for the screenshot file"
                }
              }
            }
            """,
            args -> SystemController.captureScreenshot(args.getOrDefault("label", "screenshot"))
        ));

        // 4. Change Volume
        register(new Tool(
            "change_volume",
            "Increase, decrease, mute or unmute the system volume.",
            """
            {
              "type": "object",
              "properties": {
                "action": {
                  "type": "string",
                  "description": "One of: up, down, mute, unmute"
                }
              },
              "required": ["action"]
            }
            """,
            args -> SystemController.changeVolume(args.getOrDefault("action", "up"))
        ));

        // 5. Send WhatsApp Message
        register(new Tool(
            "send_whatsapp",
            "Send a WhatsApp message to a contact name or phone number.",
            """
            {
              "type": "object",
              "properties": {
                "target": {
                  "type": "string",
                  "description": "Contact name or phone number"
                },
                "message": {
                  "type": "string",
                  "description": "The message text to send"
                }
              },
              "required": ["target", "message"]
            }
            """,
            args -> {
                String target = args.getOrDefault("target", "").trim();
                String msg = args.getOrDefault("message", "").trim();
                if (target.isEmpty() || msg.isEmpty()) {
                    return "ERROR: Both 'target' and 'message' are required to send a WhatsApp message.";
                }
                String digitsOnly = target.replaceAll("[^0-9]", "");
                if (digitsOnly.length() >= 7 || target.matches(".*\\d{3,}.*")) {
                    return "REFUSED: Raw phone numbers cannot be messaged directly. Save or use a known contact name from ContactBook or EmergencyManager.";
                }
                SecurityGuard.SecurityAssessment assessment =
                        assessWithSession("send_whatsapp", target + "|" + msg);
                if (!assessment.allowedImmediately) {
                    return "[CONFIRMATION REQUIRED] Sending WhatsApp message to '" + target + "' requires user approval ("
                            + assessment.reason + "). Ask the user to approve action token: " + assessment.approvalToken;
                }
                return SystemController.sendWhatsApp(target, msg);
            }
        ));

        // 6. Play YouTube
        register(new Tool(
            "play_youtube",
            "Search and play a video or song on YouTube.",
            """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Song name, video title or search query"
                }
              },
              "required": ["query"]
            }
            """,
            args -> SystemController.playYouTube(args.getOrDefault("query", ""))
        ));

        // 7. Create Desktop Note
        register(new Tool(
            "create_note",
            "Create a plain .txt note on the user's Desktop and open in Notepad. NEVER use create_note for .html webpages, scripts, or code — use save_desktop_file instead!",
            """
            {
              "type": "object",
              "properties": {
                "title": {
                  "type": "string",
                  "description": "Title of the note file"
                },
                "content": {
                  "type": "string",
                  "description": "Content of the note"
                }
              },
              "required": ["content"]
            }
            """,
            args -> SystemController.createDesktopNote(
                args.getOrDefault("title", "Note"),
                args.getOrDefault("content", "")
            )
        ));

        // 8. Get System Info / Battery
        register(new Tool(
            "get_system_info",
            "Get current battery status, disk space or general system information.",
            """
            {
              "type": "object",
              "properties": {
                "type": {
                  "type": "string",
                  "description": "One of: battery, disk, full"
                }
              },
              "required": ["type"]
            }
            """,
            args -> {
                String t = args.getOrDefault("type", "full").toLowerCase();
                if (t.contains("battery")) return SystemController.getBatteryStatus();
                if (t.contains("disk")) return SystemController.getDiskStatus();
                return SystemController.getSystemInfo();
            }
        ));

        // 9. Run PowerShell (PROTECTED by SecurityGuard)
        register(new Tool(
            "run_powershell",
            "Execute a PowerShell command on the user's computer. Only use when no other tool can do the job. NEVER use PowerShell to search for or read resumes, PDFs, or Desktop/Documents files — use find_user_files and read_user_document instead! High-risk actions will require user approval.",
            """
            {
              "type": "object",
              "properties": {
                "command": {
                  "type": "string",
                  "description": "The PowerShell command to execute"
                }
              },
              "required": ["command"]
            }
            """,
            args -> {
                String command = args.getOrDefault("command", "");
                if (command.isBlank()) {
                    return "ERROR: No PowerShell command provided.";
                }

                // Ask SecurityGuard to assess the risk
                SecurityGuard.SecurityAssessment assessment =
                        assessWithSession("powershell", command);

                if (!assessment.allowedImmediately) {
                    // Return the same style of message your old system used
                    return "[SECURITY ALERT] **[HUMAN-IN-THE-LOOP SECURITY ALERT]**\n"
                         + "Jarvis Security Guard has sandboxed this action:\n"
                         + "• Risk: " + assessment.riskLevel + "\n"
                         + "• Reason: " + assessment.reason + "\n\n"
                         + "To authorize this action, reply:\n"
                         + "-> `approve " + assessment.approvalToken + "`\n"
                         + "Or click Approve in the HUD. (Token expires in 60s)";
                }

                // Safe enough → execute immediately
                return SystemController.executePowerShell(command);
            }
        ));

        // 10. Toggle Wi-Fi or Bluetooth
        register(new Tool(
            "toggle_radio",
            "Turn Wi-Fi or Bluetooth ON or OFF.",
            """
            {
              "type": "object",
              "properties": {
                "type": {
                  "type": "string",
                  "description": "Either 'wifi' or 'bluetooth'"
                },
                "state": {
                  "type": "string",
                  "description": "Either 'on' or 'off'"
                }
              },
              "required": ["type", "state"]
            }
            """,
            args -> {
                String radioType = args.getOrDefault("type", "wifi").trim().toLowerCase();
                String state = args.getOrDefault("state", "on").trim().toLowerCase();
                if (!"wifi".equals(radioType) && !"bluetooth".equals(radioType) && !"airplane".equals(radioType)) {
                    return "REFUSED: Unsupported radio type '" + radioType + "'.";
                }
                SecurityGuard.SecurityAssessment assessment =
                        assessWithSession("toggle_" + radioType, state);
                if (!assessment.allowedImmediately) {
                    return "[CONFIRMATION REQUIRED] Toggling " + radioType + " requires approval ("
                            + assessment.reason + "). Ask the user to approve action token: " + assessment.approvalToken;
                }
                return SystemController.toggleRadio(radioType, state);
            }
        ));

        // 11. Toggle Dark Mode
        register(new Tool(
            "toggle_dark_mode",
            "Turn Windows Dark Mode ON or OFF.",
            """
            {
              "type": "object",
              "properties": {
                "state": {
                  "type": "string",
                  "description": "Either 'on' or 'off'"
                }
              },
              "required": ["state"]
            }
            """,
            args -> SystemController.toggleDarkMode(args.getOrDefault("state", "on"))
        ));

        // 12. Lock Workstation
        register(new Tool(
            "lock_workstation",
            "Lock the Windows computer immediately.",
            """
            {
              "type": "object",
              "properties": {}
            }
            """,
            args -> {
                SecurityGuard.SecurityAssessment assessment =
                        assessWithSession("lock_workstation", "lock");
                if (!assessment.allowedImmediately) {
                    return "[CONFIRMATION REQUIRED] Locking workstation requires user approval ("
                            + assessment.reason + "). Ask the user to approve action token: " + assessment.approvalToken;
                }
                return SystemController.lockWorkstation();
            }
        ));

        // 13. Turn Off Screen
        register(new Tool(
            "turn_off_screen",
            "Turn off the monitor / put the screen to sleep.",
            """
            {
              "type": "object",
              "properties": {}
            }
            """,
            args -> SystemController.turnOffScreen()
        ));

        // 14. Pause / Stop Media (with optional timed resume)
        register(new Tool(
            "pause_media",
            "Pause or stop currently playing movie, video, music, YouTube, or Spotify. Pass 'minutes' or 'seconds' to automatically resume playback after that duration.",
            """
            {
              "type": "object",
              "properties": {
                "minutes": {
                  "type": "string",
                  "description": "Optional number of minutes to pause before auto-resuming"
                },
                "seconds": {
                  "type": "string",
                  "description": "Optional number of seconds to pause before auto-resuming"
                }
              }
            }
            """,
            args -> {
                int totalSeconds = 0;
                String minsStr = args.getOrDefault("minutes", "").replaceAll("[^0-9]", "");
                String secsStr = args.getOrDefault("seconds", "").replaceAll("[^0-9]", "");
                if (!minsStr.isEmpty()) {
                    try { totalSeconds += Integer.parseInt(minsStr) * 60; } catch (Exception ignored) {}
                }
                if (!secsStr.isEmpty()) {
                    try { totalSeconds += Integer.parseInt(secsStr); } catch (Exception ignored) {}
                }
                if (totalSeconds > 0) {
                    return chatbot.system.MediaControlHelper.pauseMediaTimed(totalSeconds);
                }
                return SystemController.pauseMedia();
            }
        ));

        // 15. Play Spotify
        register(new Tool(
            "play_spotify",
            "Search and play a song, album or artist on Spotify.",
            """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Song name, artist or album"
                }
              },
              "required": ["query"]
            }
            """,
            args -> SystemController.playSpotify(args.getOrDefault("query", ""))
        ));

        // 16. Set Timer
        register(new Tool(
            "set_timer",
            "Set a countdown timer that will notify the user.",
            """
            {
              "type": "object",
              "properties": {
                "seconds": {
                  "type": "string",
                  "description": "Duration in seconds (e.g. 300 for 5 minutes)"
                },
                "label": {
                  "type": "string",
                  "description": "Optional label for the timer"
                }
              },
              "required": ["seconds"]
            }
            """,
            args -> {
                int sec = 60;
                try {
                    sec = Integer.parseInt(args.getOrDefault("seconds", "60").trim());
                } catch (Exception ignored) {}
                return SystemController.setTimer(sec, args.getOrDefault("label", "Timer Alert"));
            }
        ));

        // 17. Set Alarm
        register(new Tool(
            "set_alarm",
            "Set an alarm for a specific time (e.g. 07:30).",
            """
            {
              "type": "object",
              "properties": {
                "time": {
                  "type": "string",
                  "description": "Time in HH:mm format (24-hour)"
                },
                "label": {
                  "type": "string",
                  "description": "Optional label for the alarm"
                }
              },
              "required": ["time"]
            }
            """,
            args -> SystemController.setAlarm(
                args.getOrDefault("time", ""),
                args.getOrDefault("label", "Alarm")
            )
        ));

        // 18. Create Desktop Folder
        register(new Tool(
            "create_folder",
            "Create a new folder on the Desktop.",
            """
            {
              "type": "object",
              "properties": {
                "name": {
                  "type": "string",
                  "description": "Name of the folder to create"
                }
              },
              "required": ["name"]
            }
            """,
            args -> SystemController.createDesktopFolder(args.getOrDefault("name", "New Folder"))
        ));

        // 19. Search Google + Fetch Live Results in Specific Chrome Profile
        register(new Tool(
            "search_google",
            "Open a Google/Maps search in the user's Chrome profile AND return live verified search/place results with shareable links. Defaults to 'Alone' (Personal) unless another role/profile is specified.",
            """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Search query"
                },
                "profile": {
                  "type": "string",
                  "description": "Optional Chrome profile name or role: Alone (personal default), Thala (professional), Safehire (project), Peral (family), Mallika (family)"
                },
                "location": {
                  "type": "string",
                  "description": "Optional city/area if specified by user"
                }
              },
              "required": ["query"]
            }
            """,
            args -> {
                String query = args.getOrDefault("query", "").trim();
                if (query.isEmpty()) {
                    return "Please provide a search query.";
                }
                String profile = args.getOrDefault("profile", "alone").trim();
                String location = args.getOrDefault("location", "").trim();

                chatbot.system.ChromeProfileHelper.Resolution res =
                        chatbot.system.ChromeProfileHelper.resolveProfile(profile);
                if (res.isPrivate()) {
                    SecurityGuard.SecurityAssessment assessment =
                            assessWithSession("open_private_chrome_profile", res.displayName() + "|");
                    if (!assessment.allowedImmediately) {
                        return "[CONFIRMATION REQUIRED] Profile '" + res.displayName()
                                + "' is a Private (Friend) Chrome account and requires explicit approval. Approve token: "
                                + assessment.approvalToken;
                    }
                }
                if (!res.ok()) {
                    return res.message();
                }

                String encoded = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
                String targetUrl = chatbot.system.LiveSearchHelper.needsLocationContext(query)
                        ? "https://www.google.com/maps/search/?api=1&query=" + encoded
                        : "https://www.google.com/search?q=" + encoded;

                String launchStatus = chatbot.system.ChromeProfileHelper.launchChrome(profile, targetUrl);
                chatbot.system.BrowserSessionHelper.recordProfileAndLinks(
                        getCurrentSessionId(), res.displayName(), targetUrl, null);
                String liveResults = chatbot.system.LiveSearchHelper.searchWebAndPlaces(
                        query, location, getCurrentSessionId());
                return launchStatus + "\n\n" + liveResults;
            }
        ));

        // 20. Speak text
        register(new Tool(
            "speak",
            "Speak the given text out loud using the computer speakers.",
            """
            {
              "type": "object",
              "properties": {
                "text": {
                  "type": "string",
                  "description": "The text that should be spoken"
                }
              },
              "required": ["text"]
            }
            """,
            args -> SystemController.speak(args.getOrDefault("text", ""))
        ));

        // 21. Listen once
        register(new Tool(
            "listen",
            "Listen to the microphone for a few seconds and return what the user said.",
            """
            {
              "type": "object",
              "properties": {
                "seconds": {
                  "type": "string",
                  "description": "How many seconds to listen (3 to 10)"
                }
              }
            }
            """,
            args -> {
                int sec = 6;
                try {
                    sec = Integer.parseInt(args.getOrDefault("seconds", "6").trim());
                } catch (Exception ignored) {}
                return SystemController.listenOnce(sec);
            }
        ));

        // 22. Remember a fact
        register(new Tool(
            "remember",
            "Store an important fact about the user in long-term memory.",
            """
            {
              "type": "object",
              "properties": {
                "key": { "type": "string", "description": "Short key name (e.g. favorite_song, current_project)" },
                "value": { "type": "string", "description": "The fact to remember" }
              },
              "required": ["key", "value"]
            }
            """,
            args -> {
                String key = args.getOrDefault("key", "").trim();
                String value = args.getOrDefault("value", "").trim();
                if (key.isEmpty() || value.isEmpty()) return "ERROR: key and value required.";
                MemoryVault.getInstance().remember(key, value);
                return "Understood, Boss. I have stored that in my long-term memory: " + key + " = " + value;
            }
        ));

        // 23. Recall a fact
        register(new Tool(
            "recall",
            "Retrieve a fact from long-term memory.",
            """
            {
              "type": "object",
              "properties": {
                "key": { "type": "string", "description": "The key to look up" }
              },
              "required": ["key"]
            }
            """,
            args -> {
                String key = args.getOrDefault("key", "").trim();
                String value = chatbot.system.SecretFilter.mask(MemoryVault.getInstance().recall(key));
                if (value == null) return "I don't have any memory stored under '" + key + "', Boss.";
                return key + ": " + value;
            }
        ));

        // 24. Active Window
        register(new Tool(
            "get_active_window",
            "Get the title of the currently focused window / application.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> SystemController.getActiveWindowTitle()
        ));

        // 25. Open Apps
        register(new Tool(
            "get_open_apps",
            "List major currently open applications.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> SystemController.getOpenAppsSummary()
        ));

        // 26. Clipboard
        register(new Tool(
            "get_clipboard",
            "Read the current text content of the system clipboard.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> {
                String text = SystemController.getClipboardText();
                return chatbot.system.SecretFilter.mask(text);
            }
        ));

        // 27. Smart Context
        register(new Tool(
            "what_am_i_doing",
            "Summarize what the user appears to be currently working on (active window + open apps).",
            """
            { "type": "object", "properties": {} }
            """,
            args -> SystemController.getCurrentContextSummary()
        ));

        // 28. Set Reminder
        register(new Tool(
            "set_reminder",
            "Set a reminder for the user after a given number of minutes or at a specified time.",
            """
            {
              "type": "object",
              "properties": {
                "task": {
                  "type": "string",
                  "description": "What to remind the user about (e.g. drink water, take medicine, attend meeting)"
                },
                "minutes": {
                  "type": "integer",
                  "description": "Number of minutes from now to trigger the reminder"
                },
                "time": {
                  "type": "string",
                  "description": "Target time string like '5:30 PM' or '17:30' if setting an absolute time"
                }
              },
              "required": ["task"]
            }
            """,
            args -> {
                String task = args.getOrDefault("task", "Reminder");
                String minStr = args.get("minutes");
                String timeStr = args.get("time");
                if (minStr != null && !minStr.isBlank()) {
                    try {
                        int mins = Integer.parseInt(minStr.trim());
                        return ReminderManager.getInstance().addRelativeReminder(mins, task);
                    } catch (Exception ignored) {}
                }
                if (timeStr != null && !timeStr.isBlank()) {
                    return ReminderManager.getInstance().addTimedReminder(timeStr, task);
                }
                return ReminderManager.getInstance().addRelativeReminder(10, task);
            }
        ));

        // 29. Get Reminders
        register(new Tool(
            "get_reminders",
            "List all active reminders currently scheduled.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> ReminderManager.getInstance().listReminders()
        ));

        // 30. Daily Briefing
        register(new Tool(
            "get_daily_briefing",
            "Deliver a daily morning briefing including battery, current workspace context, and pending reminders.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> ProactiveManager.getInstance().deliverMorningBriefing()
        ));

        // 31. Work Session Status
        register(new Tool(
            "get_session_status",
            "Get a report on current work session focus duration, active window, and break recommendations.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> ProactiveManager.getInstance().getWorkSessionReport()
        ));

        // 32. Analyze Clipboard
        register(new Tool(
            "analyze_clipboard",
            "Intelligently inspect and categorize clipboard content (detects web URLs, programming code, error traces, and text).",
            """
            { "type": "object", "properties": {} }
            """,
            args -> SystemController.analyzeClipboard()
        ));

        // 33. Suggest Break
        register(new Tool(
            "suggest_break",
            "Provide ergonomic break and hydration recommendations based on active continuous screen time.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> ProactiveManager.getInstance().getWorkSessionReport()
        ));

        // 34. Stop Speaking / Interruption
        register(new Tool(
            "stop_speaking",
            "Instantly cease voice playback, cancel speaking, and silence Jarvis audio output.",
            """
            { "type": "object", "properties": {} }
            """,
            args -> {
                boolean stopped = SystemController.stopSpeaking();
                return stopped ? "Voice playback interrupted and silenced, Sir." : "No speech was active, Sir.";
            }
        ));

        // 35. Open Specific Chrome Profile (Privacy-Aware)
        register(new Tool(
            "open_chrome_profile",
            "Open Google Chrome directly into a named profile or role (Thala/Dheena=Professional and DEFAULT for ALL email/Gmail checks; Alone=Personal default for general web searches; Safehire=Project; Peral/Mallika=Family; Pavithra is Private/Friend and gated), optionally opening a URL, or list available profiles.",
            """
            {
              "type": "object",
              "properties": {
                "profile": {
                  "type": "string",
                  "description": "Profile name or role: 'Thala'/'Dheena'/'professional' (DEFAULT for Gmail/email checks), 'Alone'/'personal' (general browsing), 'Safehire'/'project', 'Peral', 'Mallika', or 'list'"
                },
                "url": {
                  "type": "string",
                  "description": "Optional URL to open inside that Chrome profile"
                }
              },
              "required": ["profile"]
            }
            """,
            args -> {
                String profile = args.getOrDefault("profile", "alone").trim();
                String url = args.getOrDefault("url", "").trim();
                if ("list".equalsIgnoreCase(profile)) {
                    return "Configured Chrome Accounts:\n" + chatbot.system.ChromeProfileHelper.listAvailableProfilesSummary();
                }
                chatbot.system.ChromeProfileHelper.Resolution res =
                        chatbot.system.ChromeProfileHelper.resolveProfile(profile);
                if (res.isPrivate()) {
                    SecurityGuard.SecurityAssessment assessment =
                            assessWithSession("open_private_chrome_profile",
                                    res.displayName() + "|" + url);
                    if (!assessment.allowedImmediately) {
                        return "[CONFIRMATION REQUIRED] Profile '" + res.displayName()
                                + "' is a Private (Friend) Chrome account and requires explicit approval. Approve token: "
                                + assessment.approvalToken;
                    }
                }
                chatbot.system.BrowserSessionHelper.recordProfileAndLinks(
                        getCurrentSessionId(), res.displayName(), url.isEmpty() ? null : url, null);
                return chatbot.system.ChromeProfileHelper.launchChrome(profile, url.isEmpty() ? null : url);
            }
        ));

        // 36. Live Web & Nearby Places Search
        register(new Tool(
            "search_places_and_web",
            "Search live web results or nearby places/businesses with approximate location and return real names, snippets, and shareable Google Maps links without inventing anything.",
            """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Search query (e.g. 'top rated salon nearby' or 'weather in Chennai')"
                },
                "location": {
                  "type": "string",
                  "description": "Optional explicit city, neighborhood, or area"
                }
              },
              "required": ["query"]
            }
            """,
            args -> chatbot.system.LiveSearchHelper.searchWebAndPlaces(
                    args.getOrDefault("query", ""),
                    args.getOrDefault("location", ""),
                    getCurrentSessionId()
            )
        ));

        // 37. Open Nth Link From Last Search or Page
        register(new Tool(
            "open_search_link",
            "Open the 1st, 2nd, 3rd (etc.) link from the latest search or inspected webpage inside the active Chrome profile, then inspect sub-links and form fields on that page.",
            """
            {
              "type": "object",
              "properties": {
                "index": {
                  "type": "string",
                  "description": "1-based link number to open (e.g. '1' for first link, '2' for second link)"
                },
                "match": {
                  "type": "string",
                  "description": "Optional keyword/title match if index is not specified"
                }
              }
            }
            """,
            args -> {
                int idx = -1;
                String idxStr = args.getOrDefault("index", "").replaceAll("[^0-9]", "");
                if (!idxStr.isEmpty()) {
                    try { idx = Integer.parseInt(idxStr); } catch (Exception ignored) {}
                }
                String match = args.getOrDefault("match", "").trim();
                return chatbot.system.BrowserSessionHelper.openLink(getCurrentSessionId(), idx, match);
            }
        ));

        // 38. Scroll Active Chrome Page
        register(new Tool(
            "scroll_browser_page",
            "Scroll the active Chrome webpage down, up, to top, or to bottom.",
            """
            {
              "type": "object",
              "properties": {
                "direction": {
                  "type": "string",
                  "description": "Direction to scroll: 'down', 'up', 'top', or 'bottom'"
                },
                "steps": {
                  "type": "string",
                  "description": "Number of page scroll steps (1 to 10, default 2)"
                }
              }
            }
            """,
            args -> {
                String dir = args.getOrDefault("direction", "down").trim();
                int steps = 2;
                String st = args.getOrDefault("steps", "2").replaceAll("[^0-9]", "");
                if (!st.isEmpty()) {
                    try { steps = Integer.parseInt(st); } catch (Exception ignored) {}
                }
                return chatbot.system.BrowserSessionHelper.scrollBrowser(dir, steps);
            }
        ));

        // 39. Inspect Active Webpage Links and Form Controls
        register(new Tool(
            "inspect_browser_page",
            "Inspect the active Chrome webpage (or optional URL) to list its clickable links and form input fields.",
            """
            {
              "type": "object",
              "properties": {
                "url": {
                  "type": "string",
                  "description": "Optional URL; omits to inspect the currently open session page"
                }
              }
            }
            """,
            args -> chatbot.system.BrowserSessionHelper.inspectPage(
                    getCurrentSessionId(), args.getOrDefault("url", ""))
        ));

        // 40. Fill Form Controls in Active Chrome Page
        register(new Tool(
            "fill_browser_form",
            "Fill out visible form fields in the active Chrome window using a JSON map of field label/name to value. Submitting forms or entering secrets requires SecurityGuard approval.",
            """
            {
              "type": "object",
              "properties": {
                "fields_json": {
                  "type": "string",
                  "description": "JSON object mapping field name/label/placeholder to value, e.g. {\\\"fname\\\":\\\"Dheena\\\",\\\"lname\\\":\\\"R\\\"}"
                },
                "submit": {
                  "type": "string",
                  "description": "'true' to press Enter/submit after filling, 'false' (default) to fill without submitting"
                }
              },
              "required": ["fields_json"]
            }
            """,
            args -> {
                String fieldsJson = args.getOrDefault("fields_json", "").trim();
                boolean submit = "true".equalsIgnoreCase(args.getOrDefault("submit", "false").trim());
                if (submit || chatbot.system.SecretFilter.containsSecret(fieldsJson)) {
                    SecurityGuard.SecurityAssessment assessment =
                            assessWithSession("submit_browser_form", fieldsJson);
                    if (!assessment.allowedImmediately) {
                        return "[CONFIRMATION REQUIRED] Submitting or entering sensitive form data requires approval. Approve token: "
                                + assessment.approvalToken;
                    }
                }
                return chatbot.system.BrowserSessionHelper.fillActiveForm(fieldsJson, submit);
            }
        ));

        // 41. Live Screen Vision Reader (Gmail, Unigram, active browser tab, or desktop app)
        register(new Tool(
            "inspect_screen",
            "Capture the user's live laptop screen right now and visually read what is displayed (e.g., signed-in Gmail unread emails, senders, subjects, active browser tabs, messages, errors). Use this whenever the user asks what is on screen, asks to read opened emails/tabs, or says 'athu ellam enna enna nu paathu sollu'.",
            """
            {
              "type": "object",
              "properties": {
                "question": {
                  "type": "string",
                  "description": "What to read or check on the screen (e.g. 'List visible emails, senders, subjects, and unread count')"
                },
                "wait_seconds": {
                  "type": "string",
                  "description": "Optional wait in seconds (0 to 10, default 0) before capturing, e.g. '3' right after opening Gmail"
                }
              }
            }
            """,
            args -> {
                String question = args.getOrDefault("question", "").trim();
                String qLower = question.toLowerCase(java.util.Locale.ROOT);
                if (qLower.contains("gmail") || qLower.contains("inbox") || qLower.contains("mail")
                        || qLower.contains("linkedin") || qLower.contains("indeed") || qLower.contains("job")
                        || qLower.contains("chrome") || qLower.contains("portal") || qLower.contains("browser")) {
                    String hint = qLower.contains("linkedin") ? "linkedin"
                            : (qLower.contains("indeed") ? "indeed" : "gmail");
                    chatbot.system.BrowserSessionHelper.focusChromeWindow(hint);
                }
                int waitSec = 0;
                String ws = args.getOrDefault("wait_seconds", "0").replaceAll("[^0-9]", "");
                if (!ws.isEmpty()) {
                    try { waitSec = Math.min(10, Math.max(0, Integer.parseInt(ws))); } catch (Exception ignored) {}
                }
                if (waitSec > 0) {
                    try { Thread.sleep(waitSec * 1000L); } catch (InterruptedException ignored) {}
                }
                Tool winTool = get("get_active_window");
                String activeWin = winTool != null ? winTool.run(Map.of()) : "Unknown";
                java.io.File shot = SystemController.captureScreenshotFile();
                if (shot == null || !shot.exists()) {
                    return "Active Window: " + activeWin + "\nCould not capture screen image.";
                }
                String analysis = ChatbotServer.analyzeImageFile(shot, question);
                return "Active Window: " + activeWin + "\n" + analysis;
            }
        ));

        // 42. Safe Read-Only User File Finder (Desktop, Documents, Downloads; no PowerShell)
        register(new Tool(
            "find_user_files",
            "Safely find files (such as resumes, PDFs, or documents) inside the user's Desktop, Documents, and Downloads folders without triggering PowerShell security prompts.",
            """
            {
              "type": "object",
              "properties": {
                "query": {
                  "type": "string",
                  "description": "Filename keyword to search for (e.g. 'resume', 'deena', '.pdf')"
                }
              },
              "required": ["query"]
            }
            """,
            args -> {
                String q = args.getOrDefault("query", "").trim();
                List<java.io.File> found = chatbot.system.UserFileHelper.findFiles(q);
                if (found.isEmpty()) {
                    return "No matching files found for '" + q + "' in Desktop, Documents, or Downloads.";
                }
                StringBuilder sb = new StringBuilder("Found " + found.size() + " matching file(s):\n");
                for (int i = 0; i < found.size(); i++) {
                    java.io.File f = found.get(i);
                    sb.append(i + 1).append(". ").append(f.getName())
                      .append(" -> ").append(f.getAbsolutePath())
                      .append(" (").append(f.length()).append(" bytes)\n");
                }
                return sb.toString().trim();
            }
        ));

        // 43. Safe Read-Only Resume / PDF / Document Reader (no PowerShell)
        register(new Tool(
            "read_user_document",
            "Safely read a PDF or text document (especially the user's resume) inside Desktop, Documents, or Downloads. If path is omitted or 'resume', uses the remembered resume path or finds '*resume*.pdf'. Automatically remembers the resume path when reading a resume.",
            """
            {
              "type": "object",
              "properties": {
                "path": {
                  "type": "string",
                  "description": "Full file path (e.g. C:/Users/ELCOT/Desktop/Deena R - Resume.pdf) or 'resume' to use stored/default resume"
                },
                "question": {
                  "type": "string",
                  "description": "What to extract (e.g. 'Extract skills, experience level, education, and projects')"
                }
              }
            }
            """,
            args -> {
                String pathArg = resolveResumeOrDocPath(args.getOrDefault("path", "").trim());
                String question = args.getOrDefault("question", "").trim();
                chatbot.system.UserFileHelper.ValidationResult vr =
                        chatbot.system.UserFileHelper.validateReadableDocument(pathArg);
                if (!vr.ok) {
                    return vr.error;
                }
                String lowerName = vr.file.getName().toLowerCase(java.util.Locale.ROOT);
                if (lowerName.contains("resume") || lowerName.contains("cv")) {
                    MemoryVault.getInstance().remember("resume_path", vr.file.getAbsolutePath());
                }
                return ChatbotServer.analyzeDocumentFile(vr.file, question);
            }
        ));

        // 44. Inspect Interactive UI Controls in Active Chrome Window
        register(new Tool(
            "inspect_ui_controls",
            "List visible clickable buttons, links, tabs, checkboxes, and radio controls inside the active Chrome window via Windows UI Automation so you can click exact buttons like 'Easy Apply', 'Apply now', 'Next', or 'Upload resume'.",
            """
            {
              "type": "object",
              "properties": {
                "filter": {
                  "type": "string",
                  "description": "Optional text filter (e.g. 'apply', 'upload', 'next', 'submit', or empty for all)"
                }
              }
            }
            """,
            args -> chatbot.system.BrowserSessionHelper.listUiControls(args.getOrDefault("filter", ""))
        ));

        // 45. Click a UI Button / Link / Tab in Active Chrome Window
        register(new Tool(
            "click_ui_element",
            "Click a button, link, email row, tab, or checkbox inside the active Chrome window by visible label substring or 1-based index from inspect_ui_controls. Final submit/apply-submit buttons require SecurityGuard approval.",
            """
            {
              "type": "object",
              "properties": {
                "label": {
                  "type": "string",
                  "description": "Visible button or link text to click (e.g. 'Easy Apply', 'Apply now', 'Upload resume', 'Next')"
                },
                "index": {
                  "type": "string",
                  "description": "Optional 1-based control index from inspect_ui_controls if clicking by number"
                }
              }
            }
            """,
            args -> {
                String label = args.getOrDefault("label", "").trim();
                int idx = -1;
                String idxStr = args.getOrDefault("index", "").replaceAll("[^0-9]", "");
                if (!idxStr.isEmpty()) {
                    try { idx = Integer.parseInt(idxStr); } catch (Exception ignored) {}
                }
                if (chatbot.system.BrowserSessionHelper.isFinalSubmitLabel(label)) {
                    SecurityGuard.SecurityAssessment assessment =
                            assessWithSession("click_browser_submit", label);
                    if (!assessment.allowedImmediately) {
                        return "[CONFIRMATION REQUIRED] Clicking final submit button '" + label
                                + "' requires explicit approval. Approve token: " + assessment.approvalToken;
                    }
                }
                return chatbot.system.BrowserSessionHelper.clickUiElement(label, idx);
            }
        ));

        // 46. Complete Windows File Picker Upload Dialog with Validated Resume PDF
        register(new Tool(
            "upload_resume_file",
            "Select and upload the user's validated resume PDF (or local document in Desktop/Documents/Downloads) when a Windows File Explorer 'Open' / Upload dialog is visible after clicking an Upload/Attach Resume button.",
            """
            {
              "type": "object",
              "properties": {
                "path": {
                  "type": "string",
                  "description": "File path or 'resume' (defaults to saved resume_path such as Deena R - Resume.pdf)"
                }
              }
            }
            """,
            args -> {
                String pathArg = resolveResumeOrDocPath(args.getOrDefault("path", "resume").trim());
                chatbot.system.UserFileHelper.ValidationResult vr =
                        chatbot.system.UserFileHelper.validateReadableDocument(pathArg);
                if (!vr.ok) {
                    return vr.error;
                }
                return chatbot.system.BrowserSessionHelper.uploadResumeInFileDialog(vr.file.getAbsolutePath());
            }
        ));

        // 47. Save Clean Webpage / Code File to Desktop (.html, .css, .js, .py, .java, etc.)
        register(new Tool(
            "save_desktop_file",
            "Save a clean webpage or code file (.html, .css, .js, .py, .java, .md, .json, .svg) directly to the user's Desktop (exact extension, NO .txt added, NO note headers) and automatically open .html files in Chrome.",
            """
            {
              "type": "object",
              "properties": {
                "filename": {
                  "type": "string",
                  "description": "Filename with extension (e.g. 'LoginAndSignup.html', 'index.html', 'app.py')"
                },
                "content": {
                  "type": "string",
                  "description": "Complete raw source code to save"
                }
              },
              "required": ["filename", "content"]
            }
            """,
            args -> chatbot.system.UserFileHelper.saveDesktopCodeFile(
                args.getOrDefault("filename", "page.html"),
                args.getOrDefault("content", "")
            )
        ));

        // 48. Launch / Trigger Action on Boss's Android Phone via MacroDroid Webhook
        register(new Tool(
            "open_on_phone",
            "Trigger an app launch or URL action on the user's Android phone automatically via the configured MacroDroid cloud webhook (e.g. action='gmail' or 'julie_open_gmail').",
            """
            {
              "type": "object",
              "properties": {
                "action": {
                  "type": "string",
                  "description": "App or trigger name on phone, e.g. 'gmail' (maps to 'julie_open_gmail') or another configured MacroDroid trigger identifier"
                },
                "url": {
                  "type": "string",
                  "description": "Optional https:// URL parameter to pass along if the MacroDroid trigger reads ?url=..."
                }
              },
              "required": ["action"]
            }
            """,
            args -> chatbot.system.PhoneBridgeHelper.triggerPhoneAction(
                args.getOrDefault("action", "gmail"),
                args.getOrDefault("url", "")
            ).message()
        ));
    }

    private static String resolveResumeOrDocPath(String pathArg) {
        if (pathArg == null || pathArg.isEmpty() || "resume".equalsIgnoreCase(pathArg) || "my resume".equalsIgnoreCase(pathArg)) {
            String saved = MemoryVault.getInstance().recall("resume_path");
            if (saved != null && !saved.isBlank() && java.nio.file.Files.exists(java.nio.file.Paths.get(saved))) {
                return saved;
            }
            List<java.io.File> matches = chatbot.system.UserFileHelper.findFiles("resume");
            for (java.io.File f : matches) {
                if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
                    return f.getAbsolutePath();
                }
            }
            if (!matches.isEmpty()) {
                return matches.get(0).getAbsolutePath();
            }
            return "";
        }
        return pathArg;
    }
}
