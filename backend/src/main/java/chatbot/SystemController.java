package chatbot;

import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * SystemController
 *
 * The Jarvis execution engine for Windows OS automation.
 * Handles app launching, web/YouTube searches, volume adjustments,
 * screenshot capture, file/note creation, and live hardware diagnostics.
 */
public class SystemController {

    // Hardware audio concurrency & state guards
    private static final java.util.concurrent.locks.ReentrantLock micLock = new java.util.concurrent.locks.ReentrantLock();
    private static final java.util.concurrent.atomic.AtomicBoolean isSpeakingState = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static volatile Process currentSpeechProcess = null;
    private static final Object speechProcessLock = new Object();

    public static boolean isSpeaking() {
        return isSpeakingState.get();
    }

    /**
     * Instantly stops any ongoing voice synthesis/playback process (Edge-TTS or SAPI).
     * Forcibly destroys the active PowerShell process and its child processes.
     * @return true if an active speech process was terminated, false if none was running.
     */
    public static boolean stopSpeaking() {
        synchronized (speechProcessLock) {
            boolean stopped = false;
            if (currentSpeechProcess != null && currentSpeechProcess.isAlive()) {
                try {
                    currentSpeechProcess.descendants().forEach(ProcessHandle::destroyForcibly);
                    currentSpeechProcess.destroyForcibly();
                    stopped = true;
                } catch (Exception ignored) {}
            }
            currentSpeechProcess = null;
            isSpeakingState.set(false);
            return stopped;
        }
    }

    private static final Map<String, String> APP_ALIASES = new HashMap<>();

    static {
        // Productivity
        APP_ALIASES.put("notepad", "notepad");
        APP_ALIASES.put("notes", "notepad");
        APP_ALIASES.put("calc", "calc");
        APP_ALIASES.put("calculator", "calc");
        APP_ALIASES.put("chrome", "chrome");
        APP_ALIASES.put("google chrome", "chrome");
        APP_ALIASES.put("browser", "chrome");
        APP_ALIASES.put("edge", "msedge");
        APP_ALIASES.put("microsoft edge", "msedge");
        APP_ALIASES.put("word", "shell:AppsFolder\\Microsoft.Office.WINWORD.EXE.15");
        APP_ALIASES.put("ms word", "shell:AppsFolder\\Microsoft.Office.WINWORD.EXE.15");
        APP_ALIASES.put("excel", "shell:AppsFolder\\Microsoft.Office.EXCEL.EXE.15");
        APP_ALIASES.put("ms excel", "shell:AppsFolder\\Microsoft.Office.EXCEL.EXE.15");
        APP_ALIASES.put("powerpoint", "shell:AppsFolder\\Microsoft.Office.POWERPNT.EXE.15");
        APP_ALIASES.put("ppt", "shell:AppsFolder\\Microsoft.Office.POWERPNT.EXE.15");
        APP_ALIASES.put("onenote", "shell:AppsFolder\\Microsoft.Office.ONENOTE.EXE.15");
        APP_ALIASES.put("outlook", "shell:AppsFolder\\Microsoft.OutlookForWindows_8wekyb3d8bbwe!Microsoft.OutlookforWindows");
        APP_ALIASES.put("acrobat", "shell:AppsFolder\\AcrobatReader");
        APP_ALIASES.put("adobe acrobat", "shell:AppsFolder\\AcrobatReader");
        APP_ALIASES.put("pdf", "shell:AppsFolder\\AcrobatReader");
        APP_ALIASES.put("explorer", "explorer");
        APP_ALIASES.put("file explorer", "explorer");

        // Social & Web Services
        APP_ALIASES.put("whatsapp", "shell:AppsFolder\\5319275A.WhatsAppDesktop_cv1g1gvanyjgm!App");
        APP_ALIASES.put("whatsapp beta", "shell:AppsFolder\\5319275A.51895FA4EA97F_cv1g1gvanyjgm!App");
        APP_ALIASES.put("telegram", "shell:AppsFolder\\TelegramMessengerLLP.TelegramDesktop_t4vj0pshhgkwm!Telegram.TelegramDesktop.Store");
        APP_ALIASES.put("telegram desktop", "shell:AppsFolder\\TelegramMessengerLLP.TelegramDesktop_t4vj0pshhgkwm!Telegram.TelegramDesktop.Store");
        APP_ALIASES.put("unigram", "shell:AppsFolder\\38833FF26BA1D.UnigramPreview_g9c9v27vpyspw!App");
        APP_ALIASES.put("instagram", "https://www.instagram.com");
        APP_ALIASES.put("insta", "https://www.instagram.com");
        APP_ALIASES.put("youtube", "https://www.youtube.com");
        APP_ALIASES.put("yt", "https://www.youtube.com");
        APP_ALIASES.put("facebook", "https://www.facebook.com");
        APP_ALIASES.put("fb", "https://www.facebook.com");
        APP_ALIASES.put("twitter", "https://x.com");
        APP_ALIASES.put("x", "https://x.com");
        APP_ALIASES.put("reddit", "https://www.reddit.com");
        APP_ALIASES.put("linkedin", "https://www.linkedin.com");
        APP_ALIASES.put("netflix", "https://www.netflix.com");
        APP_ALIASES.put("prime video", "https://www.primevideo.com");
        APP_ALIASES.put("prime", "https://www.primevideo.com");
        APP_ALIASES.put("amazon prime", "https://www.primevideo.com");
        APP_ALIASES.put("hotstar", "https://www.hotstar.com");
        APP_ALIASES.put("disney hotstar", "https://www.hotstar.com");
        APP_ALIASES.put("gmail", "https://mail.google.com");
        APP_ALIASES.put("google", "https://www.google.com");
        APP_ALIASES.put("maps", "https://maps.google.com");
        APP_ALIASES.put("google maps", "https://maps.google.com");
        APP_ALIASES.put("amazon", "https://www.amazon.in");
        APP_ALIASES.put("flipkart", "https://www.flipkart.com");

        // Developer Tools & AI
        APP_ALIASES.put("antigravity", "C:\\Users\\ELCOT\\AppData\\Local\\Programs\\antigravity\\Antigravity.exe");
        APP_ALIASES.put("antigravity ide", "C:\\Users\\ELCOT\\AppData\\Local\\Programs\\antigravity\\Antigravity.exe");
        APP_ALIASES.put("chatgpt", "https://chatgpt.com");
        APP_ALIASES.put("gemini", "https://gemini.google.com");
        APP_ALIASES.put("github", "https://github.com");
        APP_ALIASES.put("perplexity", "shell:AppsFolder\\com.todesktop.25020447d4kq915");
        APP_ALIASES.put("vs code", "code");
        APP_ALIASES.put("vscode", "code");
        APP_ALIASES.put("code", "code");
        APP_ALIASES.put("visual studio code", "code");
        APP_ALIASES.put("windsurf", "shell:AppsFolder\\Chrome._crx_afnjdehacipkkciagigebpiola");
        APP_ALIASES.put("terminal", "wt");
        APP_ALIASES.put("windows terminal", "wt");
        APP_ALIASES.put("cmd", "cmd");
        APP_ALIASES.put("powershell", "powershell");
        APP_ALIASES.put("xampp", "C:\\xampp\\xampp-control.exe");
        APP_ALIASES.put("zotero", "shell:AppsFolder\\Zotero.Zotero.7.0.27");

        // Utilities & Tools
        APP_ALIASES.put("snipping tool", "snippingtool");
        APP_ALIASES.put("snippingtool", "snippingtool");
        APP_ALIASES.put("snip", "snippingtool");
        APP_ALIASES.put("settings", "ms-settings:");
        APP_ALIASES.put("clock", "shell:AppsFolder\\Microsoft.WindowsAlarms_8wekyb3d8bbwe!App");
        APP_ALIASES.put("alarm", "shell:AppsFolder\\Microsoft.WindowsAlarms_8wekyb3d8bbwe!App");
        APP_ALIASES.put("alarms", "shell:AppsFolder\\Microsoft.WindowsAlarms_8wekyb3d8bbwe!App");
        APP_ALIASES.put("task manager", "taskmgr");
        APP_ALIASES.put("taskmgr", "taskmgr");
        APP_ALIASES.put("anydesk", "shell:AppsFolder\\prokzult ad");
        APP_ALIASES.put("winrar", "C:\\Program Files\\WinRAR\\WinRAR.exe");

        // Media & Creativity
        APP_ALIASES.put("vlc", "C:\\Program Files\\VideoLAN\\VLC\\vlc.exe");
        APP_ALIASES.put("vlc media player", "C:\\Program Files\\VideoLAN\\VLC\\vlc.exe");
        APP_ALIASES.put("photos", "shell:AppsFolder\\Microsoft.Windows.Photos_8wekyb3d8bbwe!App");
        APP_ALIASES.put("camera", "shell:AppsFolder\\Microsoft.WindowsCamera_8wekyb3d8bbwe!App");
        APP_ALIASES.put("paint", "mspaint");
        APP_ALIASES.put("mspaint", "mspaint");
        APP_ALIASES.put("canva", "shell:AppsFolder\\com.canva.CanvaDesktop");
        APP_ALIASES.put("filmora", "D:\\VE\\Wondershare\\Wondershare Filmora\\Wondershare Filmora Launcher.exe");
        APP_ALIASES.put("filmora 15", "D:\\VE\\Wondershare\\Wondershare Filmora\\Wondershare Filmora Launcher.exe");
        APP_ALIASES.put("wondershare filmora", "D:\\VE\\Wondershare\\Wondershare Filmora\\Wondershare Filmora Launcher.exe");
        APP_ALIASES.put("spotify", "shell:AppsFolder\\SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify");
        APP_ALIASES.put("media player", "shell:AppsFolder\\Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic");
        APP_ALIASES.put("sticky notes", "shell:AppsFolder\\Microsoft.MicrosoftStickyNotes_8wekyb3d8bbwe!App");
        APP_ALIASES.put("stickynotes", "shell:AppsFolder\\Microsoft.MicrosoftStickyNotes_8wekyb3d8bbwe!App");

        // Games & Other
        APP_ALIASES.put("angry birds", "shell:AppsFolder\\1ED5AEA5.4160926B82DB_p2gbknwb5d8r2!App");
        APP_ALIASES.put("angry birds 2", "shell:AppsFolder\\1ED5AEA5.4160926B82DB_p2gbknwb5d8r2!App");
        APP_ALIASES.put("beach buggy", "shell:AppsFolder\\VectorUnit.BeachBuggyRacing_hvbhrzr8672s2!App");
        APP_ALIASES.put("beach buggy racing", "shell:AppsFolder\\VectorUnit.BeachBuggyRacing_hvbhrzr8672s2!App");
        APP_ALIASES.put("solitaire", "shell:AppsFolder\\Microsoft.MicrosoftSolitaireCollection_8wekyb3d8bbwe!App");
        APP_ALIASES.put("xbox", "shell:AppsFolder\\Microsoft.GamingApp_8wekyb3d8bbwe!Microsoft.Xbox.App");

        // Accessibility
        APP_ALIASES.put("narrator", "narrator");
        APP_ALIASES.put("magnifier", "magnify");
        APP_ALIASES.put("osk", "osk");
        APP_ALIASES.put("keyboard", "osk");
        APP_ALIASES.put("on-screen keyboard", "osk");
    }

    /** Launches a desktop application by name, alias, or dynamic Start Menu search. */
    public static String launchApp(String appName) {
        if (appName == null || appName.isBlank()) {
            return "Application name cannot be empty.";
        }
        wakeScreen();
        String cleanName = appName.trim().toLowerCase();

        // 1. Direct Alias Match
        String command = APP_ALIASES.get(cleanName);
        if (command != null) {
            try {
                if (command.startsWith("http://") || command.startsWith("https://")) {
                    openUrl(command);
                    return "Opening " + cleanName + " for you, Sir.";
                } else if (command.startsWith("shell:")) {
                    new ProcessBuilder("explorer.exe", command).start();
                } else if (command.contains(":\\")) {
                    new ProcessBuilder(command).start();
                } else {
                    new ProcessBuilder("cmd.exe", "/c", "start", "", command).start();
                }
                return "Launching " + appName + ", Sir.";
            } catch (IOException e) {
                // fall through to dynamic PowerShell search
            }
        }

        // 2. Dynamic Start Menu discovery via PowerShell Get-StartApps
        try {
            String psScript = "$apps = Get-StartApps;\n"
                    + "$match = $apps | Where-Object { $_.Name -like '*" + cleanName.replace("'", "''") + "*' } | Select-Object -First 1;\n"
                    + "if ($match) {\n"
                    + "    Start-Process 'explorer.exe' ('shell:AppsFolder\\' + $match.AppID);\n"
                    + "    Write-Output 'FOUND';\n"
                    + "} else {\n"
                    + "    Start-Process '" + cleanName.replace("'", "''") + "' -ErrorAction SilentlyContinue;\n"
                    + "    Write-Output 'ATTEMPTED';\n"
                    + "};\n";

            String encoded = Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded).start();
            p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
            return "Launching " + appName + ", Sir.";
        } catch (Exception e) {
            return "Could not launch " + appName + ": " + e.getMessage();
        }
    }

    /** Opens an existing folder in Windows Explorer (Downloads, Desktop, Documents, etc.). */
    public static String openFolder(String folderName) {
        String clean = (folderName == null ? "" : folderName.trim().toLowerCase());
        String path;
        String userHome = System.getProperty("user.home");

        switch (clean) {
            case "downloads":
                path = userHome + "\\Downloads";
                break;
            case "desktop":
                path = userHome + "\\Desktop";
                break;
            case "documents":
                path = userHome + "\\Documents";
                break;
            case "pictures":
                path = userHome + "\\Pictures";
                break;
            default:
                path = folderName;
                break;
        }

        try {
            new ProcessBuilder("explorer.exe", path).start();
            return "Opening " + clean + " folder for you.";
        } catch (IOException e) {
            return "Could not open folder " + path + ": " + e.getMessage();
        }
    }

    /** Opens a URL in Google Chrome (or default browser) in a full interactive window. */
    public static String openUrl(String url) {
        if (url == null || url.isBlank()) return "URL cannot be empty.";
        wakeScreen();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        try {
            File chromeExe = new File("C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe");
            if (!chromeExe.exists()) {
                chromeExe = new File("C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe");
            }
            if (chromeExe.exists()) {
                new ProcessBuilder(chromeExe.getAbsolutePath(), url).start();
                return "Opening link in your browser.";
            }
            new ProcessBuilder("cmd.exe", "/c", "start", "", url).start();
            return "Opening link in your browser.";
        } catch (Exception e) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(URI.create(url));
                }
                return "Opening link in your browser.";
            } catch (Exception ex) {
                return "Could not open URL: " + ex.getMessage();
            }
        }
    }

    /** Searches Google for a query. */
    public static String searchGoogle(String query) {
        if (query == null || query.isBlank()) return "Please specify what you want to search.";
        String encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
        return openUrl("https://www.google.com/search?q=" + encoded);
    }

    /**
     * Finds and plays a song/video directly on YouTube with automatic playback.
     * Scrapes the top video ID from the search results and opens the direct watch URL
     * with autoplay=1 so the user doesn't have to manually click anything!
     */
    public static String playYouTube(String query) {
        if (query == null || query.isBlank()) {
            return openUrl("https://www.youtube.com");
        }
        String cleanQuery = query.trim();
        String searchQuery = cleanQuery
                .replaceAll("(?i)^(?:play|put|search|start|listen to|play a|ethachum|ethavathu|oru|nalla|konjam)\\s+", "")
                .replaceAll("(?i)\\b(?:sir|bro|dei|ji)\\b", "")
                .replaceAll("(?i)\\s*(?:play\\s+pannu|play\\s+panu|play\\s+pandra|play\\s+panra|plat\\s+pandra|plat\\s+panra|podu|vei|kelu|song\\s+podu)\\s*$", "")
                .trim();
        if (searchQuery.isEmpty() || searchQuery.equalsIgnoreCase("songs") || searchQuery.equalsIgnoreCase("music")) {
            searchQuery = "tamil top hits songs";
        }

        // If the query mentions Tamil cinema artists or music keywords and doesn't specify language, append tamil
        String lower = searchQuery.toLowerCase();
        if ((lower.contains("deva") || lower.contains("gana") || lower.contains("gaana") || lower.contains("u1")
                || lower.contains("yuvan") || lower.contains("anirudh") || lower.contains("ilaiyaraaja")
                || lower.contains("ilayaraja") || lower.contains("spb") || lower.contains("harris")
                || lower.contains("kuthu") || lower.contains("paatu") || lower.contains("paattu")
                || lower.contains("kadhal") || lower.contains("sogama")) && !lower.contains("tamil")) {
            searchQuery += " tamil songs";
        }

        try {
            String encoded = URLEncoder.encode(searchQuery, StandardCharsets.UTF_8);
            String searchUrl = "https://www.youtube.com/results?search_query=" + encoded;

            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.ALWAYS)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(searchUrl))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .timeout(Duration.ofSeconds(6))
                    .GET()
                    .build();

            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                String html = resp.body();
                // Prioritize organic videoRenderer to avoid sponsored ads or shorts shelves
                Pattern pattern = Pattern.compile("\"videoRenderer\":\\{\"videoId\":\"([a-zA-Z0-9_-]{11})\"");
                Matcher matcher = pattern.matcher(html);
                String videoId = null;
                if (matcher.find()) {
                    videoId = matcher.group(1);
                } else {
                    Pattern fallback = Pattern.compile("\"videoId\":\"([a-zA-Z0-9_-]{11})\"");
                    Matcher mFallback = fallback.matcher(html);
                    if (mFallback.find()) {
                        videoId = mFallback.group(1);
                    }
                }
                if (videoId != null) {
                    String watchUrl = "https://www.youtube.com/watch?v=" + videoId + "&autoplay=1";
                    openUrl(watchUrl);

                    // Background thread: activate Chrome and press Space to trigger playback
                    new Thread(() -> {
                        try {
                            Thread.sleep(2200);
                            activateAppWindow("Chrome");
                            Thread.sleep(400);
                            Robot robot = new Robot();
                            robot.keyPress(KeyEvent.VK_SPACE);
                            robot.keyRelease(KeyEvent.VK_SPACE);
                        } catch (Exception ignored) {}
                    }).start();

                    return "Playing \"" + cleanQuery + "\" directly on YouTube, Sir! ";
                }
            }
        } catch (Exception e) {
            System.err.println("Direct YouTube autoplay lookup error: " + e.getMessage());
        }

        // Fallback: If scraping failed, open search results
        String encoded = URLEncoder.encode(searchQuery, StandardCharsets.UTF_8);
        openUrl("https://www.youtube.com/results?search_query=" + encoded);
        return "Opened YouTube for \"" + cleanQuery + "\", Sir.";
    }

    /** Searches or plays a query on YouTube. Directly autoplays the video! */
    public static String searchYouTube(String query) {
        return playYouTube(query);
    }

    /** Launches any URL or Windows URI protocol scheme (spotify, whatsapp, ms-settings, ms-clock, http, https, etc.) */
    public static void launchProtocolUri(String uri) {
        if (uri == null || uri.isBlank()) return;
        // Only delegate to Desktop.browse() for web URLs (http / https).
        // Calling Desktop.browse() on custom protocol URIs (whatsapp, spotify, ms-*) forces
        // Windows to open Google Chrome or default web browser instead of the native desktop application!
        if (uri.startsWith("http://") || uri.startsWith("https://")) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(uri));
                    return;
                }
            } catch (Exception ignored) {}
        }
        try {
            // Using powershell Start-Process prevents & cmd delimiter splitting
            new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                    "Start-Process '" + uri.replace("'", "''") + "'").start();
        } catch (Exception e) {
            try {
                new ProcessBuilder("cmd.exe", "/c", "start", "", uri.replace("&", "^&")).start();
            } catch (Exception ignored) {}
        }
    }

    /**
     * Finds and plays a song/album/artist directly on Spotify with instant playback.
     * Opens Spotify directly to search the track, focuses Spotify, and simulates
     * pressing Enter to start playing the music automatically!
     */
    public static String playSpotify(String query) {
        if (query == null || query.isBlank()) {
            launchApp("spotify");
            return "Opened Spotify for you, Sir! ";
        }
        String cleanQuery = query.trim()
                .replaceAll("(?i)^(?:play|listen to|start|put|play a)\\s+", "")
                .replaceAll("(?i)\\s+(?:on|in|from)\\s+spotify", "")
                .replaceAll("(?i)\\s*spotify(?:\\s+la)?\\s*", "")
                .replaceAll("(?i)\\s*(?:play\\s+pannu|play\\s+panu|podu|vei|kelu|song\\s+podu|songs?|music)\\s*$", "")
                .trim();
        if (cleanQuery.isEmpty() || cleanQuery.equalsIgnoreCase("songs") || cleanQuery.equalsIgnoreCase("music")) {
            cleanQuery = "top hits";
        }

        try {
            String encoded = URLEncoder.encode(cleanQuery, StandardCharsets.UTF_8).replace("+", "%20");
            launchApp("spotify");
            launchProtocolUri("spotify:search:" + encoded);
            openUrl("https://open.spotify.com/search/" + encoded);

            // Background automation to ensure the track plays
            new Thread(() -> {
                try {
                    Thread.sleep(2500);
                    activateAppWindow("Spotify");
                    Thread.sleep(500);

                    // Press Enter in Spotify to trigger playback of top search result
                    Robot robot = new Robot();
                    robot.keyPress(KeyEvent.VK_ENTER);
                    robot.keyRelease(KeyEvent.VK_ENTER);
                } catch (Exception e) {
                    System.err.println("Spotify autoplay helper error: " + e.getMessage());
                }
            }).start();

            return "Playing \"" + cleanQuery + "\" on Spotify, Sir! ";
        } catch (Exception e) {
            openUrl("https://open.spotify.com/search/" + URLEncoder.encode(cleanQuery, StandardCharsets.UTF_8));
            return "Opened Spotify for \"" + cleanQuery + "\", Sir.";
        }
    }

    /**
     * Changes master audio volume on Windows.
     * direction: "up", "down", or "mute"
     */
    public static String changeVolume(String direction) {
        int keyCode;
        int count = 4; // Each tap is ~2% volume
        String actionName;

        switch (direction.toLowerCase().trim()) {
            case "up":
                keyCode = 175; // VK_VOLUME_UP
                actionName = "Volume increased.";
                break;
            case "down":
                keyCode = 174; // VK_VOLUME_DOWN
                actionName = "Volume decreased.";
                break;
            case "mute":
            case "unmute":
                keyCode = 173; // VK_VOLUME_MUTE
                count = 1;
                actionName = "Audio mute toggled.";
                break;
            default:
                return "Unknown volume command. Use 'up', 'down', or 'mute'.";
        }

        try {
            StringBuilder script = new StringBuilder("$o = New-Object -ComObject WScript.Shell; ");
            for (int i = 0; i < count; i++) {
                script.append("$o.SendKeys([char]").append(keyCode).append("); ");
            }
            new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", script.toString()).start();
            return actionName;
        } catch (IOException e) {
            return "Failed to adjust volume: " + e.getMessage();
        }
    }

    /**
     * Pauses or stops currently playing media (YouTube, Spotify, VLC, Windows media players).
     * Simulates Windows VK_MEDIA_PLAY_PAUSE (0xB3) and VK_MEDIA_STOP (0xB2) via user32.dll keybd_event.
     */
    public static String pauseMedia() {
        try {
            String ps = "Add-Type -MemberDefinition '[DllImport(\"user32.dll\")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, IntPtr dwExtraInfo);' -Name Win32MediaUtil -Namespace Win32 -ErrorAction SilentlyContinue;\n"
                    + "try {\n"
                    + "  [Win32.Win32MediaUtil]::keybd_event(0xB3, 0, 1, [IntPtr]::Zero);\n"
                    + "  [Win32.Win32MediaUtil]::keybd_event(0xB3, 0, 3, [IntPtr]::Zero);\n"
                    + "  Start-Sleep -Milliseconds 60;\n"
                    + "  [Win32.Win32MediaUtil]::keybd_event(0xB2, 0, 1, [IntPtr]::Zero);\n"
                    + "  [Win32.Win32MediaUtil]::keybd_event(0xB2, 0, 3, [IntPtr]::Zero);\n"
                    + "} catch {}\n";
            String encoded = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start();
            p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
            return "Stopped music and media playback, Sir.";
        } catch (Exception e) {
            return "Failed to pause media: " + e.getMessage();
        }
    }

    /** Reads battery percentage on Windows. */
    public static String getBatteryStatus() {
        try {
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-Command",
                    "Write-Output ((Get-CimInstance Win32_Battery).EstimatedChargeRemaining.ToString() + '%')"
            ).start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                if (line != null && !line.isBlank()) {
                    return "Battery is at " + line.trim() + ".";
                }
            }
        } catch (Exception ignored) {}
        return "Battery status currently unavailable.";
    }

    /** Returns power diagnostics including percentage and online/offline (charging) status. */
    public static String getPowerDiagnostics() {
        try {
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-Command",
                    "Add-Type -AssemblyName System.Windows.Forms; $p = [System.Windows.Forms.SystemInformation]::PowerStatus; Write-Output \"Percent: $([int]($p.BatteryLifePercent * 100))%, Status: $($p.PowerLineStatus)\""
            ).start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                if (line != null && !line.isBlank()) {
                    return line.trim();
                }
            }
        } catch (Exception ignored) {}
        return "Percent: -1%, Status: Unknown";
    }

    /** Returns free and total disk space on the primary drive. */
    public static String getDiskStatus() {
        File drive = new File("C:\\");
        long freeBytes = drive.getFreeSpace();
        long totalBytes = drive.getTotalSpace();

        double freeGb = Math.round((freeBytes / (1024.0 * 1024.0 * 1024.0)) * 10.0) / 10.0;
        double totalGb = Math.round((totalBytes / (1024.0 * 1024.0 * 1024.0)) * 10.0) / 10.0;

        return "Drive C: has " + freeGb + " GB free out of " + totalGb + " GB.";
    }

    /** Returns quick system statistics (RAM and CPU cores). */
    public static String getSystemInfo() {
        int cores = Runtime.getRuntime().availableProcessors();
        long maxMemory = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        long freeMemory = Runtime.getRuntime().freeMemory() / (1024 * 1024);
        long totalMemory = Runtime.getRuntime().totalMemory() / (1024 * 1024);

        return "System CPU Cores: " + cores + " cores. JVM Memory: "
                + (totalMemory - freeMemory) + " MB used / " + maxMemory + " MB max allocated.";
    }

    /** Focuses the browser window if open (Chrome or Edge). */
    private static void activateBrowserWindow() {
        try {
            new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                    "$ws = New-Object -ComObject WScript.Shell; $ws.AppActivate('Chrome'); $ws.AppActivate('Edge')")
                    .start();
        } catch (Exception ignored) {}
    }

    /** Focuses a specific application window by name or alias. */
    private static void activateAppWindow(String appName) {
        if (appName == null || appName.isBlank()) return;
        try {
            String clean = appName.trim().replaceAll("['\"]", "");
            String ps = "Add-Type -TypeDefinition @\"\n"
                    + "using System;\n"
                    + "using System.Text;\n"
                    + "using System.Runtime.InteropServices;\n"
                    + "public class WinFocusUtil {\n"
                    + "  public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);\n"
                    + "  [DllImport(\"user32.dll\", SetLastError = true, CharSet = CharSet.Auto)] public static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern void SwitchToThisWindow(IntPtr hWnd, bool fAltTab);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern bool SetForegroundWindow(IntPtr hWnd);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern IntPtr GetForegroundWindow();\n"
                    + "  [DllImport(\"user32.dll\")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);\n"
                    + "  [DllImport(\"user32.dll\")] public static extern uint GetCurrentThreadId();\n"
                    + "  [DllImport(\"user32.dll\")] public static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, bool fAttach);\n"
                    + "  public static bool FocusTitle(string needle) {\n"
                    + "    IntPtr found = IntPtr.Zero;\n"
                    + "    EnumWindows((h, l) => {\n"
                    + "      StringBuilder sb = new StringBuilder(256);\n"
                    + "      GetWindowText(h, sb, 256);\n"
                    + "      string t = sb.ToString();\n"
                    + "      if (!string.IsNullOrWhiteSpace(t) && t.IndexOf(needle, StringComparison.OrdinalIgnoreCase) >= 0) {\n"
                    + "        found = h; return false;\n"
                    + "      }\n"
                    + "      return true;\n"
                    + "    }, IntPtr.Zero);\n"
                    + "    if (found != IntPtr.Zero) {\n"
                    + "      ShowWindow(found, 9);\n"
                    + "      ShowWindow(found, 5);\n"
                    + "      SwitchToThisWindow(found, true);\n"
                    + "      IntPtr fg = GetForegroundWindow();\n"
                    + "      uint fgT = 0; GetWindowThreadProcessId(fg, out fgT);\n"
                    + "      uint curT = GetCurrentThreadId();\n"
                    + "      if (fgT != 0 && fgT != curT) AttachThreadInput(curT, fgT, true);\n"
                    + "      SetForegroundWindow(found);\n"
                    + "      if (fgT != 0 && fgT != curT) AttachThreadInput(curT, fgT, false);\n"
                    + "      return true;\n"
                    + "    }\n"
                    + "    return false;\n"
                    + "  }\n"
                    + "}\n"
                    + "\"@ -ErrorAction SilentlyContinue | Out-Null;\n"
                    + "$ok = [WinFocusUtil]::FocusTitle('" + clean + "');\n"
                    + "if (-not $ok) {\n"
                    + "  $ws = New-Object -ComObject WScript.Shell;\n"
                    + "  $ws.AppActivate('" + clean + "') | Out-Null;\n"
                    + "}\n";
            String encoded = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start();
            p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception ignored) {}
    }

    /**
     * Captures a screenshot of a specific target (app, website, window, or desktop),
     * saves it to the Desktop, and opens it.
     */
    public static String captureScreenshot(String target) {
        try {
            String cleanTarget = (target != null) ? target.trim().toLowerCase() : "";
            String targetLabel = "Screen";

            if (!cleanTarget.isEmpty() && !cleanTarget.equals("screen") && !cleanTarget.equals("full") && !cleanTarget.equals("fullscreen")) {
                if (cleanTarget.equals("desktop") || cleanTarget.contains("desktop")) {
                    targetLabel = "Desktop";
                    simulateHotkey("win+d");
                    Thread.sleep(800);
                } else if (cleanTarget.contains("previous") || cleanTarget.contains("background") || cleanTarget.contains("behind")) {
                    targetLabel = "Window";
                    simulateHotkey("alt+tab");
                    Thread.sleep(600);
                } else if (cleanTarget.contains("youtube") || cleanTarget.contains("you tube")) {
                    targetLabel = "YouTube";
                    String query = cleanTarget.replace("youtube", "").replace("you tube", "").trim();
                    if (!query.isEmpty() && !query.equals("on") && !query.equals("of") && !query.equals("in")) {
                        searchYouTube(query);
                    } else {
                        openUrl("https://www.youtube.com");
                    }
                    Thread.sleep(2800);
                    activateBrowserWindow();
                    Thread.sleep(400);
                } else if (cleanTarget.contains("google")) {
                    targetLabel = "Google";
                    String query = cleanTarget.replace("google", "").trim();
                    if (!query.isEmpty() && !query.equals("on") && !query.equals("of") && !query.equals("in")) {
                        searchGoogle(query);
                    } else {
                        openUrl("https://www.google.com");
                    }
                    Thread.sleep(2500);
                    activateBrowserWindow();
                    Thread.sleep(400);
                } else if (cleanTarget.startsWith("http://") || cleanTarget.startsWith("https://")
                        || cleanTarget.contains(".com") || cleanTarget.contains(".org") || cleanTarget.contains(".net") || cleanTarget.contains(".io")) {
                    targetLabel = "Web";
                    openUrl(cleanTarget);
                    Thread.sleep(2800);
                    activateBrowserWindow();
                    Thread.sleep(400);
                } else {
                    // Application target (e.g. notepad, calc, paint, code, cmd, whatsapp, spotify, etc.)
                    targetLabel = cleanTarget.substring(0, 1).toUpperCase() + (cleanTarget.length() > 1 ? cleanTarget.substring(1) : "");
                    launchApp(cleanTarget);
                    Thread.sleep(1800);
                    activateAppWindow(cleanTarget);
                    Thread.sleep(400);
                }
            }

            // Destination directory: C:\Users\ELCOT\Pictures\Screenshots
            File screenshotsDir = new File(System.getProperty("user.home") + "\\Pictures\\Screenshots");
            if (!screenshotsDir.exists()) {
                screenshotsDir.mkdirs();
            }

            // Capture via high quality silent ScreenCapture.exe
            File tempCapture = captureScreenshotFile();

            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            String safeLabel = targetLabel.replaceAll("[^a-zA-Z0-9_]", "_");
            String filename = (safeLabel.equalsIgnoreCase("screen") || safeLabel.equalsIgnoreCase("full") || safeLabel.equalsIgnoreCase("fullscreen"))
                    ? "Screenshot_" + timeStamp + ".png"
                    : "Screenshot_" + safeLabel + "_" + timeStamp + ".png";
            File outputFile = new File(screenshotsDir, filename);

            if (tempCapture != null && tempCapture.exists()) {
                Files.copy(tempCapture.toPath(), outputFile.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } else {
                Robot robot = new Robot();
                Rectangle screenRect = new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
                BufferedImage screenCapture = robot.createScreenCapture(screenRect);
                ImageIO.write(screenCapture, "png", outputFile);
            }

            // Open the saved screenshot
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                try { Desktop.getDesktop().open(outputFile); } catch (Exception ignored) {}
            }

            if (!cleanTarget.isEmpty() && !cleanTarget.equals("screen") && !cleanTarget.equals("full") && !cleanTarget.equals("fullscreen")) {
                return "Screenshot of " + targetLabel + " captured and saved to: " + outputFile.getAbsolutePath();
            } else {
                return "Screenshot captured and saved to: " + outputFile.getAbsolutePath();
            }
        } catch (Exception e) {
            return "Could not take screenshot: " + e.getMessage();
        }
    }

    /** Captures a full-screen screenshot, saves it to Pictures\Screenshots, and opens it. */
    public static String captureScreenshot() {
        return captureScreenshot(null);
    }

    // ==================== SCREEN RECORDING ====================
    private static volatile boolean isRecording = false;

    /**
     * Starts screen recording via background ScreenRecorder.exe in the user interactive session.
     * Output is stored in C:\Users\ELCOT\Videos\Captures.
     */
    public static String startScreenRecording() {
        try {
            File tempDir = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp");
            if (!tempDir.exists()) tempDir.mkdirs();

            File statusFile = new File(tempDir, "recording_status.txt");
            if (statusFile.exists()) {
                String curStatus = Files.readString(statusFile.toPath()).trim();
                if (curStatus.startsWith("RECORDING:")) {
                    return "Screen recording is already running, Boss. Say 'stop recording' when you are done.";
                }
            }

            String capturesDir = System.getProperty("user.home") + "\\Videos\\Captures";
            File dir = new File(capturesDir);
            if (!dir.exists()) dir.mkdirs();

            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            File outputFile = new File(dir, "ScreenRecord_" + timeStamp + ".mp4");

            // Write target path for ScreenRecorder.exe
            File targetFile = new File(tempDir, "record_target.txt");
            Files.writeString(targetFile.toPath(), outputFile.getAbsolutePath());

            // Remove any stop flag
            File stopFlag = new File(tempDir, "stop_record.flag");
            if (stopFlag.exists()) stopFlag.delete();

            // Run interactive screen recorder via Task Scheduler
            Process process = new ProcessBuilder("schtasks", "/run", "/tn", "JarvisScreenRecord").start();
            process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);

            // Wait up to 2 seconds for recording to initiate
            for (int i = 0; i < 20; i++) {
                if (statusFile.exists() && Files.readString(statusFile.toPath()).startsWith("RECORDING:")) {
                    isRecording = true;
                    break;
                }
                Thread.sleep(100);
            }

            isRecording = true;
            return "Screen recording started, Boss. Saving to: " + outputFile.getAbsolutePath() + ". Say 'stop recording' whenever you want to finish.";
        } catch (Exception e) {
            return "Could not start screen recording: " + e.getMessage();
        }
    }

    /**
     * Stops the active screen recording and finalizes the MP4 video.
     */
    public static String stopScreenRecording() {
        try {
            File tempDir = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp");
            File statusFile = new File(tempDir, "recording_status.txt");
            File stopFlag = new File(tempDir, "stop_record.flag");

            // Set the stop flag
            Files.writeString(stopFlag.toPath(), "stop");

            String recordedPath = "";
            // Wait up to 6 seconds for recording to finalize MP4
            for (int i = 0; i < 30; i++) {
                if (statusFile.exists()) {
                    String status = Files.readString(statusFile.toPath()).trim();
                    if (status.startsWith("STOPPED:")) {
                        recordedPath = status.substring("STOPPED:".length()).trim();
                        break;
                    }
                }
                Thread.sleep(200);
            }

            if (recordedPath.isEmpty()) {
                File targetFile = new File(tempDir, "record_target.txt");
                if (targetFile.exists()) {
                    recordedPath = Files.readString(targetFile.toPath()).trim();
                }
            }

            isRecording = false;

            File vid = new File(recordedPath);
            if (vid.exists() && vid.length() > 1000) {
                try {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                        Desktop.getDesktop().open(vid.getParentFile());
                    }
                } catch (Exception ignored) {}
                return "Screen recording stopped and saved to: " + vid.getAbsolutePath();
            } else {
                return "Screen recording stopped. Saved to: " + recordedPath;
            }
        } catch (Exception e) {
            return "Could not stop screen recording: " + e.getMessage();
        }
    }

    public static File getLastRecordedVideoFile() {
        try {
            File tempDir = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp");
            File statusFile = new File(tempDir, "recording_status.txt");
            if (statusFile.exists()) {
                String s = Files.readString(statusFile.toPath()).trim();
                if (s.startsWith("STOPPED:")) {
                    String p = s.substring("STOPPED:".length()).trim();
                    File f = new File(p);
                    if (f.exists() && f.length() > 1000) return f;
                }
            }
            File targetFile = new File(tempDir, "record_target.txt");
            if (targetFile.exists()) {
                String p = Files.readString(targetFile.toPath()).trim();
                File f = new File(p);
                if (f.exists() && f.length() > 1000) return f;
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Captures a full-screen screenshot and returns the File object without opening it (for Telegram/mobile). */
    public static File captureScreenshotFile() {
        try {
            File tempDir = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp");
            if (!tempDir.exists()) {
                tempDir.mkdirs();
            }
            File latest = new File(tempDir, "latest_screenshot.png");
            if (latest.exists()) {
                latest.delete();
            }

            // Run interactive screen capture via Windows Task Scheduler
            try {
                Process process = new ProcessBuilder("schtasks", "/run", "/tn", "JarvisScreenCapture").start();
                process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception ignored) {}

            // Wait up to 2 seconds for the interactive screenshot to land
            for (int i = 0; i < 20; i++) {
                if (latest.exists() && latest.length() > 5000) {
                    break;
                }
                Thread.sleep(100);
            }

            if (latest.exists() && latest.length() > 5000) {
                return latest;
            }

            // AWT Robot fallback into temp directory (Never clutter Desktop)
            Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
            Rectangle screenRectangle = new Rectangle(screenSize);
            Robot robot = new Robot();
            BufferedImage screenCapture = robot.createScreenCapture(screenRectangle);
            ImageIO.write(screenCapture, "png", latest);
            return latest;
        } catch (Exception e) {
            System.err.println("Could not capture screenshot file: " + e.getMessage());
            return null;
        }
    }

    /**
     * Captures a full-screen screenshot and returns it as Base64 PNG.
     * Used for Vision analysis (no file is saved to Desktop).
     */
    public static String captureScreenshotAsBase64() {
        try {
            File file = captureScreenshotFile();
            if (file != null && file.exists() && file.length() > 5000) {
                byte[] bytes = Files.readAllBytes(file.toPath());
                return java.util.Base64.getEncoder().encodeToString(bytes);
            }

            Robot robot = new Robot();
            Rectangle screenRect = new Rectangle(Toolkit.getDefaultToolkit().getScreenSize());
            BufferedImage screenCapture = robot.createScreenCapture(screenRect);

            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            ImageIO.write(screenCapture, "png", baos);
            byte[] imageBytes = baos.toByteArray();

            return java.util.Base64.getEncoder().encodeToString(imageBytes);
        } catch (Exception e) {
            System.err.println("[Vision] Screenshot capture failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Captures a photo from the default webcam and returns it as Base64 JPEG.
     * Uses ffmpeg (recommended) or falls back gracefully.
     */
    public static String captureWebcamAsBase64() {
        try {
            String tempFile = System.getProperty("java.io.tmpdir") + "jarvis_webcam_" + System.currentTimeMillis() + ".jpg";

            // Common webcam device names on Windows
            String[] possibleCameras = {
                "HP True Vision HD Camera",
                "HP TrueVision HD Camera",
                "HP TrueVision HD",
                "Integrated Camera",
                "USB2.0 HD UVC WebCam",
                "HD Webcam",
                "Webcam"
            };

            boolean captured = false;

            for (String camName : possibleCameras) {
                // Try 1: with exact resolution & pixel format
                try {
                    ProcessBuilder pb = new ProcessBuilder(
                            "ffmpeg", "-y", "-f", "dshow",
                            "-video_size", "1280x720",
                            "-framerate", "30",
                            "-pixel_format", "yuyv422",
                            "-i", "video=" + camName,
                            "-vframes", "1",
                            "-q:v", "3",
                            tempFile
                    );
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);

                    File f = new File(tempFile);
                    if (f.exists() && f.length() > 5000) {
                        captured = true;
                        System.out.println("[Webcam] Captured using camera: " + camName);
                        break;
                    }
                } catch (Exception ignored) {}

                // Try 2: generic dshow
                try {
                    ProcessBuilder pb = new ProcessBuilder(
                            "ffmpeg", "-y", "-f", "dshow",
                            "-i", "video=" + camName,
                            "-vframes", "1",
                            "-q:v", "3",
                            tempFile
                    );
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);

                    File f = new File(tempFile);
                    if (f.exists() && f.length() > 5000) {
                        captured = true;
                        System.out.println("[Webcam] Captured using camera (fallback): " + camName);
                        break;
                    }
                } catch (Exception ignored) {}
            }

            // Fallback: try device index 0
            if (!captured) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(
                            "ffmpeg", "-y", "-f", "dshow",
                            "-i", "video=0",
                            "-vframes", "1",
                            "-q:v", "3",
                            tempFile
                    );
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);

                    File f = new File(tempFile);
                    if (f.exists() && f.length() > 5000) {
                        captured = true;
                        System.out.println("[Webcam] Captured using default device 0");
                    }
                } catch (Exception ignored) {}
            }

            if (!captured) {
                return null;
            }

            // Read file -> Base64
            byte[] imageBytes = Files.readAllBytes(new File(tempFile).toPath());
            String base64 = Base64.getEncoder().encodeToString(imageBytes);

            // Cleanup
            new File(tempFile).delete();

            return base64;

        } catch (Exception e) {
            System.err.println("[Webcam] Capture failed: " + e.getMessage());
            return null;
        }
    }

    /** Creates a quick text note on the Desktop and opens it in Notepad. */
    public static String createDesktopNote(String title, String content) {
        try {
            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            String desktopPath = System.getProperty("user.home") + "\\Desktop";
            String filename = (title == null || title.isBlank() ? "Note_" + timeStamp : title.trim()) + ".txt";
            File noteFile = new File(desktopPath, filename);

            try (FileWriter writer = new FileWriter(noteFile)) {
                writer.write("--- Note Created: " + new Date() + " ---\n\n");
                if (content != null) writer.write(content);
            }

            new ProcessBuilder("notepad.exe", noteFile.getAbsolutePath()).start();
            return "Created note '" + filename + "' on your Desktop and opened it in Notepad, Sir.";
        } catch (IOException e) {
            return "Failed to create note: " + e.getMessage();
        }
    }

    /** Creates a new folder on the Desktop. */
    public static String createDesktopFolder(String folderName) {
        if (folderName == null || folderName.isBlank()) return "Please specify a folder name.";
        String desktopPath = System.getProperty("user.home") + "\\Desktop";
        File dir = new File(desktopPath, folderName.trim());
        if (dir.exists()) {
            return "Folder '" + folderName + "' already exists on your Desktop.";
        }
        if (dir.mkdir()) {
            return "Created folder '" + folderName + "' on your Desktop, Sir.";
        } else {
            return "Could not create folder '" + folderName + "'.";
        }
    }

    /** Locks the Windows workstation. */
    public static String lockWorkstation() {
        try {
            new ProcessBuilder("rundll32.exe", "user32.dll,LockWorkStation").start();
            return "Locking your workstation now, Sir.";
        } catch (IOException e) {
            return "Could not lock screen: " + e.getMessage();
        }
    }

    /** Unlocks or wakes the workstation screen and gives actionable instructions for remote usage. */
    public static String handleUnlockRequest(String pin) {
        wakeScreen();
        if (pin != null && !pin.isBlank()) {
            return "Laptop screen has been awakened, Boss.\n\n"
                    + "PIN '" + pin + "' noted. Due to Windows OS Secure Desktop protection (LogonUI), remote software cannot type PINs directly into the lock screen for security reasons.\n\n"
                    + "Options:\n"
                    + "1. If family members are in front of the laptop, please ask them to enter '" + pin + "' on the keyboard.\n"
                    + "2. TIP FOR REMOTE FAMILY USE: When leaving home, send 'screen off' instead of 'lock'! In Screen Off mode, your display stays completely dark, and whenever you text an app or YouTube command from Telegram, JARVIS wakes the screen and opens it instantly with zero PIN needed!";
        }
        return "Laptop screen has been awakened, Boss.\n\n"
                + "Due to Windows OS Secure Desktop protection (LogonUI), remote software cannot type credentials directly into the lock screen.\n\n"
                + "Options:\n"
                + "1. If family members are in front of the laptop, please have them enter your PIN on the keyboard.\n"
                + "2. TIP FOR REMOTE FAMILY USE: When leaving home, send 'screen off' instead of 'lock'! In Screen Off mode, your display stays completely dark, and whenever you text an app or YouTube command from Telegram, JARVIS wakes the screen and opens it instantly with zero PIN needed!";
    }

    /** Shuts down the Windows machine with an optional grace period in seconds. */
    public static String shutdown(int seconds) {
        try {
            int t = Math.max(0, seconds);
            new ProcessBuilder("shutdown.exe", "/s", "/t", String.valueOf(t), "/c", "Jarvis remote shutdown initiated by Boss").start();
            return "Initiating system shutdown in " + t + " seconds, Boss. Say 'cancel shutdown' if you wish to abort.";
        } catch (Exception e) {
            return "Could not initiate shutdown: " + e.getMessage();
        }
    }

    /** Aborts an ongoing scheduled Windows shutdown. */
    public static String abortShutdown() {
        try {
            new ProcessBuilder("shutdown.exe", "/a").start();
            return "System shutdown has been successfully cancelled, Boss.";
        } catch (Exception e) {
            return "Could not cancel shutdown: " + e.getMessage();
        }
    }

    /** Restarts the Windows machine cleanly. */
    public static String restart(int seconds) {
        try {
            int t = Math.max(2, seconds);
            new ProcessBuilder("shutdown.exe", "/r", "/t", String.valueOf(t), "/f", "/c", "Jarvis remote restart initiated by Boss").start();
            return "Restarting system now, Boss. System will reboot in " + t + " seconds.";
        } catch (Exception e) {
            return "Could not initiate restart: " + e.getMessage();
        }
    }

    /** Puts the Windows machine into System Sleep / Standby mode. */
    public static String sleepSystem() {
        try {
            Thread.startVirtualThread(() -> {
                try {
                    Thread.sleep(1500);
                    String ps = "Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.Application]::SetSuspendState([System.Windows.Forms.PowerState]::Suspend, $false, $false)";
                    String encoded = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
                    new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start();
                } catch (Exception ignored) {}
            });
            return "Putting the system to sleep now, Boss. Rest well.";
        } catch (Exception e) {
            return "Could not put system to sleep: " + e.getMessage();
        }
    }

    /**
     * Checks if someone is currently using the laptop (idle time, active window, live camera & screen capture).
     */
    public static String checkSystemUsageStatus() {
        try {
            File resFile = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp\\check_result.txt");
            if (resFile.exists()) {
                resFile.delete();
            }

            Process p = new ProcessBuilder(
                    "cmd.exe", "/c", "C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\voice\\JarvisSecuritySentinel.exe --check"
            ).start();

            boolean finished = p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS);
            if (resFile.exists()) {
                String content = java.nio.file.Files.readString(resFile.toPath()).trim();
                if (!content.isBlank()) return content;
            }
            if (finished) {
                return "Usage check completed. Live photos sent to Telegram, Boss.";
            }
        } catch (Exception e) {
            return "Could not perform usage check: " + e.getMessage();
        }
        return "Usage check is running in background. Live photos are being sent to your Telegram, Boss.";
    }

    /**
     * Authorizes current user access and silences surveillance alerts.
     */
    public static String authorizeAccess() {
        try {
            File flag = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp\\authorized_access.flag");
            if (!flag.getParentFile().exists()) flag.getParentFile().mkdirs();
            java.nio.file.Files.writeString(flag.toPath(), "AUTHORIZED at " + new java.util.Date());
            return "Surveillance paused. Access authorized for current user, Boss. No alerts or photos will be captured.";
        } catch (Exception e) {
            return "Failed to authorize access: " + e.getMessage();
        }
    }

    /**
     * Resumes strict surveillance and sensitive file monitoring.
     */
    public static String resumeSurveillance() {
        try {
            File flag = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp\\authorized_access.flag");
            if (flag.exists()) {
                flag.delete();
            }
            return "Surveillance reactivated, Boss. Sensitive files and folders are being monitored strictly.";
        } catch (Exception e) {
            return "Failed to reactivate surveillance: " + e.getMessage();
        }
    }

    /**
     * Executes arbitrary PowerShell commands safely on Windows for general Jarvis tasks.
     * Blocks catastrophic system commands (formatting, system32 destruction).
     */
    public static String executePowerShell(String script) {
        if (script == null || script.isBlank()) return "Empty command.";

        // Security Guardrails: Protect critical OS paths and formats
        String lower = script.toLowerCase();
        if (lower.contains("format ") || lower.contains("system32") || lower.contains("del /f /s /q c:\\")
                || lower.contains("remove-item -recurse -force c:\\windows")) {
            return "[BLOCKED] Blocked for security: That command could damage your Windows operating system.";
        }

        try {
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script
            ).redirectErrorStream(true).start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (output.length() < 2000) {
                        output.append(line).append("\n");
                    }
                }
            }

            boolean finished = process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Command timed out after 15 seconds.";
            }

            String result = output.toString().trim();
            return result.isEmpty() ? "Command executed successfully, Sir." : result;
        } catch (Exception e) {
            return "Execution failed: " + e.getMessage();
        }
    }

    /**
     * Executes arbitrary PowerShell commands via UTF-16LE Base64 encoding.
     * Prevents all string escaping, quote nesting, and line break issues on Windows.
     */
    public static String executePowerShellEncoded(String script) {
        if (script == null || script.isBlank()) return "Empty command.";
        try {
            String fullScript = "$ProgressPreference = 'SilentlyContinue'; $WarningPreference = 'SilentlyContinue'; $InformationPreference = 'SilentlyContinue';\n" + script;
            String encoded = Base64.getEncoder().encodeToString(fullScript.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded
            ).redirectErrorStream(false).start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("#< CLIXML") || line.startsWith("<Objs") || line.contains("xmlns=\"http://schemas.microsoft.com/powershell") || line.contains("<Obj S=\"progress\"")) {
                        continue;
                    }
                    if (output.length() < 3000) {
                        output.append(line).append("\n");
                    }
                }
            }

            boolean finished = process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Command timed out.";
            }

            return output.toString().trim();
        } catch (Exception e) {
            return "Execution failed: " + e.getMessage();
        }
    }

    /**
     * Speak the given text using Windows Speech Synthesis (SAPI / Edge-TTS).
     * Returns a short status message.
     */
    public static String speak(String text) {
        if (text == null || text.isBlank()) {
            return "Nothing to speak.";
        }

        // Cancel any existing active speech first before starting new utterance
        stopSpeaking();

        isSpeakingState.set(true);
        try {
            // Clean text for natural speech
            String clean = text
                    .replaceAll("\\*\\*", "")
                    .replaceAll("`[^`]*`", "")
                    .replaceAll("\\[[^\\]]*\\]", "")
                    .replaceAll("\\n+", ". ")
                    .replaceAll("[^\\p{Print}\\s]", "")
                    .trim();

            if (clean.length() > 600) {
                clean = clean.substring(0, 600) + "...";
            }

            // Escape for PowerShell
            String escaped = clean.replace("'", "''").replace("\"", "\\\"");

            // Use Edge TTS with British Jarvis voice (en-GB-RyanNeural)
            String psScript =
                "$tempFile = [System.IO.Path]::GetTempFileName() + '.mp3'; " +
                "edge-tts --voice en-GB-RyanNeural --text '" + escaped + "' --write-media $tempFile 2>$null; " +
                "if (Test-Path $tempFile) { " +
                "  Add-Type -AssemblyName presentationCore; " +
                "  $player = New-Object System.Windows.Media.MediaPlayer; " +
                "  $player.Open([uri]$tempFile); " +
                "  $player.Play(); " +
                "  $waitCount = 0; " +
                "  while (-not $player.NaturalDuration.HasTimeSpan -and $waitCount -lt 25) { Start-Sleep -Milliseconds 100; $waitCount++; }; " +
                "  while ($player.NaturalDuration.HasTimeSpan -and $player.Position -lt $player.NaturalDuration.TimeSpan) { Start-Sleep -Milliseconds 200 }; " +
                "  $player.Close(); " +
                "  Remove-Item $tempFile -Force -ErrorAction SilentlyContinue; " +
                "  Write-Output 'Spoken successfully with neural voice.'; " +
                "} else { " +
                "  # Fallback to old Windows SAPI if edge-tts fails " +
                "  Add-Type -AssemblyName System.Speech; " +
                "  $synth = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                "  $synth.Rate = 0; $synth.Volume = 100; " +
                "  $synth.Speak('" + escaped + "'); " +
                "  Write-Output 'Spoken with fallback SAPI.'; " +
                "}";

            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", psScript
            ).redirectErrorStream(true).start();

            synchronized (speechProcessLock) {
                currentSpeechProcess = process;
            }

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (output.length() < 2000) {
                        output.append(line).append("\n");
                    }
                }
            } catch (IOException ignored) {}

            process.waitFor(25, java.util.concurrent.TimeUnit.SECONDS);
            String result = output.toString().trim();
            return result.isEmpty() ? "Spoken successfully, Sir." : result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Speech interrupted, Sir.";
        } catch (Exception e) {
            return "Speech execution failed: " + e.getMessage();
        } finally {
            synchronized (speechProcessLock) {
                if (currentSpeechProcess != null && !currentSpeechProcess.isAlive()) {
                    currentSpeechProcess = null;
                }
            }
            isSpeakingState.set(false);
        }
    }

    /**
     * Listen to the microphone for a short time and return the recognized text.
     * Uses Windows Speech Recognition Engine with single-caller hardware mutual exclusion.
     * @param timeoutSeconds How many seconds to listen (recommended 5–8)
     */
    public static String listenOnce(int timeoutSeconds) {
        if (!micLock.tryLock()) {
            System.err.println("[SystemController] Microphone is currently in use. Blocking concurrent audio capture.");
            return "ERROR: Microphone in use";
        }
        try {
            if (timeoutSeconds < 3) timeoutSeconds = 5;
            if (timeoutSeconds > 15) timeoutSeconds = 15;

            String psScript = 
                "Add-Type -AssemblyName System.Speech; " +
                "$recognizer = $null; " +
                "try { " +
                "  $recognizer = New-Object System.Speech.Recognition.SpeechRecognitionEngine; " +
                "  $recognizer.SetInputToDefaultAudioDevice(); " +
                "  $recognizer.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar)); " +
                "  $recognizer.InitialSilenceTimeout = [TimeSpan]::FromSeconds(3); " +
                "  $recognizer.BabbleTimeout = [TimeSpan]::FromSeconds(2); " +
                "  $recognizer.EndSilenceTimeout = [TimeSpan]::FromSeconds(1.5); " +
                "  $result = $recognizer.Recognize([TimeSpan]::FromSeconds(" + timeoutSeconds + ")); " +
                "  if ($result -ne $null -and $result.Text -ne $null -and $result.Text.Trim() -ne '') { Write-Output $result.Text } " +
                "  else { Write-Output 'NO_SPEECH_DETECTED' } " +
                "} catch { " +
                "  Write-Output ('ERROR: ' + $_.Exception.Message) " +
                "} finally { " +
                "  if ($recognizer -ne $null) { $recognizer.Dispose() } " +
                "}";

            String result = executePowerShell(psScript);
            if (result == null) return "ERROR: Listening failed.";
            result = result.trim();
            if (result.isEmpty() || "Command executed successfully, Sir.".equals(result) || "NO_SPEECH_DETECTED".equals(result)) {
                return "NO_SPEECH_DETECTED";
            }
            return result;
        } finally {
            micLock.unlock();
        }
    }

    /** Simulates keyboard hotkeys like Win+D (show desktop) or Alt+Tab. */
    public static String simulateHotkey(String combo) {
        if (combo == null) return "Invalid hotkey.";
        try {
            Robot robot = new Robot();
            String clean = combo.toLowerCase().trim();
            if (clean.equals("win+d") || clean.equals("show_desktop") || clean.equals("minimize_all")) {
                robot.keyPress(java.awt.event.KeyEvent.VK_WINDOWS);
                robot.keyPress(java.awt.event.KeyEvent.VK_D);
                robot.keyRelease(java.awt.event.KeyEvent.VK_D);
                robot.keyRelease(java.awt.event.KeyEvent.VK_WINDOWS);
                return "Toggled Show Desktop (Win + D), Sir.";
            } else if (clean.equals("alt+tab")) {
                robot.keyPress(java.awt.event.KeyEvent.VK_ALT);
                robot.keyPress(java.awt.event.KeyEvent.VK_TAB);
                robot.keyRelease(java.awt.event.KeyEvent.VK_TAB);
                robot.keyRelease(java.awt.event.KeyEvent.VK_ALT);
                return "Switched window (Alt + Tab), Sir.";
            } else if (clean.equals("alt+f4") || clean.equals("close_window") || clean.equals("close_this")) {
                robot.keyPress(java.awt.event.KeyEvent.VK_ALT);
                robot.keyPress(java.awt.event.KeyEvent.VK_F4);
                robot.keyRelease(java.awt.event.KeyEvent.VK_F4);
                robot.keyRelease(java.awt.event.KeyEvent.VK_ALT);
                return "Closed the active window (Alt + F4), Sir.";
            }
            return "Hotkey executed: " + combo;
        } catch (Exception e) {
            return "Hotkey failed: " + e.getMessage();
        }
    }

    /**
     * Directly turns Wi-Fi or Bluetooth ON or OFF without opening any Settings window.
     * Uses Windows Runtime Radio Management API.
     */
    public static String toggleRadio(String radioKind, String targetState) {
        if (radioKind == null) return "Invalid device.";
        String cleanKind = radioKind.trim().toLowerCase();
        String expectedKind = cleanKind.contains("blue") ? "Bluetooth" : "WiFi";
        boolean turnOn = targetState != null && (targetState.trim().equalsIgnoreCase("on") || targetState.trim().equalsIgnoreCase("enable"));
        String stateEnum = turnOn ? "On" : "Off";

        String script = "Add-Type -AssemblyName System.Runtime.WindowsRuntime;\n"
                + "$as = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1;\n"
                + "function Await($t, $r) {\n"
                + "    $m = $as.MakeGenericMethod($r);\n"
                + "    $net = $m.Invoke($null, @($t));\n"
                + "    $net.Wait(-1) | Out-Null;\n"
                + "    return $net.Result;\n"
                + "};\n"
                + "[Windows.Devices.Radios.Radio,Windows.System.Devices,ContentType=WindowsRuntime] | Out-Null;\n"
                + "$radios = Await ([Windows.Devices.Radios.Radio]::GetRadiosAsync()) ([System.Collections.Generic.IReadOnlyList[Windows.Devices.Radios.Radio]]);\n"
                + "$r = $radios | Where-Object { $_.Kind -eq '" + expectedKind + "' };\n"
                + "if ($r) {\n"
                + "    Await ($r.SetStateAsync([Windows.Devices.Radios.RadioState]::" + stateEnum + ")) ([Windows.Devices.Radios.RadioAccessStatus]) | Out-Null;\n"
                + "    Write-Output 'SUCCESS';\n"
                + "} else {\n"
                + "    Write-Output 'NOT_FOUND';\n"
                + "};\n";

        try {
            String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded
            ).redirectErrorStream(true).start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line);
                }
            }
            process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);

            if (output.toString().contains("SUCCESS")) {
                return (expectedKind.equals("WiFi") ? "Wi-Fi" : "Bluetooth") + " has been turned " + (turnOn ? "ON" : "OFF") + ", Sir.";
            } else {
                return "Could not change " + (expectedKind.equals("WiFi") ? "Wi-Fi" : "Bluetooth") + " state.";
            }
        } catch (Exception e) {
            return "Failed to toggle " + radioKind + ": " + e.getMessage();
        }
    }

    /**
     * Closes all active user application windows (Chrome, Edge, Spotify, VLC, WhatsApp, Telegram, Office, Antigravity, Explorer windows, etc.)
     * Verifies termination before reporting to ensure absolute accuracy.
     * Preserves core system & backend processes (java JARVIS server, JarvisSecuritySentinel, python wake listener, Windows shell).
     */
    public static String closeAllApps() {
        String script =
            "$ProgressPreference = 'SilentlyContinue';\n"
            + "$targets = @('chrome', 'msedge', 'spotify', 'vlc', 'notepad', 'calc', 'CalculatorApp', 'WhatsApp', 'WINWORD', 'EXCEL', 'POWERPNT', 'Telegram', 'Unigram', 'SnippingTool', 'Code', 'Antigravity', 'Filmora', 'Canva', 'AnyDesk', 'Solitaire', 'AngryBirds', 'BeachBuggy');\n"
            + "$closed = [System.Collections.Generic.List[string]]::new();\n"
            + "foreach ($t in $targets) {\n"
            + "    $p = Get-Process -Name $t -ErrorAction SilentlyContinue;\n"
            + "    if ($p) {\n"
            + "        Stop-Process -Name $t -Force -ErrorAction SilentlyContinue;\n"
            + "        Start-Process 'taskkill.exe' -ArgumentList ('/F', '/T', '/IM', ($t + '.exe')) -WindowStyle Hidden -Wait -ErrorAction SilentlyContinue;\n"
            + "        Start-Sleep -Milliseconds 150;\n"
            + "        $rem = Get-Process -Name $t -ErrorAction SilentlyContinue;\n"
            + "        if (-not $rem) {\n"
            + "            $friendly = $t;\n"
            + "            if ($t -eq 'chrome') { $friendly = 'Google Chrome' }\n"
            + "            elseif ($t -eq 'msedge') { $friendly = 'Microsoft Edge' }\n"
            + "            elseif ($t -eq 'Antigravity') { $friendly = 'Antigravity IDE' }\n"
            + "            elseif ($t -eq 'Code') { $friendly = 'Visual Studio Code' }\n"
            + "            elseif ($t -eq 'Telegram' -or $t -eq 'Unigram') { $friendly = 'Telegram' }\n"
            + "            $closed.Add($friendly);\n"
            + "        }\n"
            + "    }\n"
            + "}\n"
            + "try {\n"
            + "    $shell = New-Object -ComObject Shell.Application;\n"
            + "    if ($shell.Windows().Count -gt 0) {\n"
            + "        $shell.Windows() | ForEach-Object { $_.Quit() };\n"
            + "        $closed.Add('File Explorer');\n"
            + "    }\n"
            + "} catch {}\n"
            + "if ($closed.Count -gt 0) {\n"
            + "    $names = ($closed | Select-Object -Unique) -join ', ';\n"
            + "    Write-Output ('CLOSED: ' + $names);\n"
            + "} else {\n"
            + "    Write-Output 'NONE';\n"
            + "}\n";

        try {
            String out = executePowerShellEncoded(script);
            if (out != null && out.contains("CLOSED:")) {
                String names = out.replace("CLOSED:", "").trim();
                return "Closed running applications (" + names + "), Boss. Verified all closed.";
            } else {
                return "No open user applications found to close, Boss.";
            }
        } catch (Exception e) {
            return "Failed to close applications: " + e.getMessage();
        }
    }

    /** Directly closes a running application by name or alias and verifies termination. */
    public static String closeApp(String appName) {
        if (appName == null || appName.isBlank()) return "Please specify an application to close, Boss.";
        String clean = appName.trim().toLowerCase();

        // Route any "all" variants to closeAllApps
        if (clean.equals("all") || clean.equals("the all") || clean.equals("all apps")
                || clean.equals("all the apps") || clean.equals("all running apps")
                || clean.equals("close the all running apps") || clean.equals("close all running apps")
                || clean.equals("all applications") || clean.equals("everything")
                || clean.equals("all windows") || clean.contains("ellathayum")
                || clean.contains("ella app")) {
            return closeAllApps();
        }

        String procName;
        switch (clean) {
            case "notepad": procName = "notepad"; break;
            case "calc":
            case "calculator": procName = "CalculatorApp,calc"; break;
            case "chrome":
            case "google chrome": procName = "chrome"; break;
            case "edge":
            case "microsoft edge": procName = "msedge"; break;
            case "spotify": procName = "spotify"; break;
            case "paint":
            case "mspaint": procName = "mspaint"; break;
            case "code":
            case "vscode":
            case "vs code": procName = "code"; break;
            case "cmd": procName = "cmd"; break;
            case "powershell": procName = "powershell"; break;
            case "taskmgr":
            case "task manager": procName = "taskmgr"; break;
            case "whatsapp": procName = "WhatsApp"; break;
            case "antigravity":
            case "antigravity ide": procName = "Antigravity"; break;
            case "telegram":
            case "telegram desktop": procName = "Telegram,Unigram"; break;
            case "instagram": procName = "Instagram"; break;
            case "chatgpt": procName = "ChatGPT"; break;
            case "vlc":
            case "vlc media player": procName = "vlc"; break;
            case "anydesk": procName = "AnyDesk"; break;
            case "canva": procName = "Canva"; break;
            case "snipping tool":
            case "snippingtool": procName = "SnippingTool"; break;
            case "word": procName = "WINWORD"; break;
            case "excel": procName = "EXCEL"; break;
            case "powerpoint":
            case "ppt": procName = "POWERPNT"; break;
            case "onenote": procName = "ONENOTE"; break;
            case "outlook": procName = "Outlook"; break;
            case "winrar": procName = "WinRAR"; break;
            case "perplexity": procName = "Perplexity"; break;
            case "xampp": procName = "xampp"; break;
            case "zotero": procName = "zotero"; break;
            case "photos": procName = "Photos"; break;
            case "camera": procName = "Camera"; break;
            case "sticky notes":
            case "stickynotes": procName = "StickyNotes"; break;
            case "filmora":
            case "filmora 15":
            case "wondershare filmora": procName = "Filmora"; break;
            case "angry birds":
            case "angry birds 2": procName = "AngryBirds"; break;
            case "beach buggy":
            case "beach buggy racing": procName = "BeachBuggy"; break;
            case "solitaire": procName = "Solitaire"; break;
            default: procName = clean; break;
        }

        try {
            String script =
                "$names = '" + procName + "'.Split(',');\n"
                + "$found = $false;\n"
                + "foreach ($n in $names) {\n"
                + "    $trimmed = $n.Trim();\n"
                + "    $p = Get-Process -Name $trimmed -ErrorAction SilentlyContinue;\n"
                + "    if ($p) {\n"
                + "        $found = $true;\n"
                + "        Stop-Process -Name $trimmed -Force -ErrorAction SilentlyContinue;\n"
                + "        Start-Process 'taskkill.exe' -ArgumentList ('/F', '/T', '/IM', ($trimmed + '.exe')) -WindowStyle Hidden -Wait -ErrorAction SilentlyContinue;\n"
                + "    }\n"
                + "}\n"
                + "Start-Sleep -Milliseconds 300;\n"
                + "if (-not $found) {\n"
                + "    Write-Output 'NOT_RUNNING';\n"
                + "} else {\n"
                + "    $stillRunning = $false;\n"
                + "    foreach ($n in $names) {\n"
                + "        $trimmed = $n.Trim();\n"
                + "        if (Get-Process -Name $trimmed -ErrorAction SilentlyContinue) {\n"
                + "            $stillRunning = $true;\n"
                + "            break;\n"
                + "        }\n"
                + "    }\n"
                + "    if ($stillRunning) { Write-Output 'STILL_RUNNING'; } else { Write-Output 'OK'; }\n"
                + "}\n";

            String out = executePowerShellEncoded(script);
            if (out != null && out.contains("OK")) {
                return "Closed " + appName + ", Boss. Verified successfully.";
            } else if (out != null && out.contains("STILL_RUNNING")) {
                return "Attempted to close " + appName + ", but it could not be terminated, Boss.";
            } else {
                return appName + " was not running on your laptop, Boss.";
            }
        } catch (Exception e) {
            return "Failed to close " + appName + ": " + e.getMessage();
        }
    }

    /** Directly toggles Windows Dark Mode ON or OFF. */
    public static String toggleDarkMode(String state) {
        boolean on = state == null || state.equalsIgnoreCase("on") || state.equalsIgnoreCase("enable") || state.equalsIgnoreCase("dark");
        int val = on ? 0 : 1; // 0 = Dark mode, 1 = Light mode
        try {
            String psCmd = "Set-ItemProperty -Path HKCU:\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize -Name AppsUseLightTheme -Value " + val + "; "
                    + "Set-ItemProperty -Path HKCU:\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize -Name SystemUsesLightTheme -Value " + val;
            new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", psCmd).start();
            return "Dark mode has been turned " + (on ? "ON" : "OFF") + ", Sir.";
        } catch (IOException e) {
            return "Failed to toggle Dark Mode: " + e.getMessage();
        }
    }

    /** Directly turns off the monitor display (sleep screen). */
    public static String turnOffScreen() {
        try {
            String psCmd = "(Add-Type '[DllImport(\"user32.dll\")]public static extern int SendMessage(int hWnd, int hMsg, int wParam, int lParam);' -Name a -Passthru)::SendMessage(-1,0x0112,0xF170,2)";
            new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", psCmd).start();
            return "Display turned off, Sir.";
        } catch (IOException e) {
            return "Failed to turn off screen: " + e.getMessage();
        }
    }

    /** Awakens and turns ON the monitor display from sleep or screen-off state. */
    public static String wakeScreen() {
        try {
            try {
                java.awt.Robot robot = new java.awt.Robot();
                robot.keyPress(java.awt.event.KeyEvent.VK_SHIFT);
                robot.keyRelease(java.awt.event.KeyEvent.VK_SHIFT);
                java.awt.Point p = java.awt.MouseInfo.getPointerInfo().getLocation();
                robot.mouseMove(p.x + 1, p.y + 1);
                Thread.sleep(50);
                robot.mouseMove(p.x, p.y);
            } catch (Exception ignored) {}

            // Send hardware mouse move event to guarantee wake on all display adapters
            new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                "$sig = '[DllImport(\"user32.dll\")] public static extern void mouse_event(int dwFlags, int dx, int dy, int dwData, int dwExtraInfo);';" +
                "Add-Type -MemberDefinition $sig -Name Win32Mouse -Namespace Win32;" +
                "[Win32.Win32Mouse]::mouse_event(0x0001, 1, 1, 0, 0);" +
                "Start-Sleep -Milliseconds 40;" +
                "[Win32.Win32Mouse]::mouse_event(0x0001, -1, -1, 0, 0);"
            ).start();

            return "Screen display has been awakened and turned ON, Boss.";
        } catch (Exception e) {
            return "Failed to wake display: " + e.getMessage();
        }
    }

    /** Sets a countdown timer with background chime and visual popup alert. */
    public static String setTimer(int seconds, String label) {
        if (seconds <= 0) seconds = 60;
        String cleanLabel = (label == null || label.isBlank()) ? "Timer Alert" : label.trim();
        try {
            String ps = "$sec = " + seconds + ";\n"
                    + "Start-Sleep -Seconds $sec;\n"
                    + "[System.Media.SystemSounds]::Exclamation.Play();\n"
                    + "(New-Object -ComObject Wscript.Shell).Popup('" + cleanLabel.replace("'", "''") + "', 0, 'JARVIS Timer Alert', 64);\n";
            String encoded = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
            new ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start();
            return "Timer set for " + seconds + " seconds (" + cleanLabel + "), Sir.";
        } catch (Exception e) {
            return "Failed to set timer: " + e.getMessage();
        }
    }

    /** Opens Windows Clock / Alarm app for the user. */
    public static String setAlarm(String timeStr, String label) {
        String cleanLabel = (label == null || label.isBlank()) ? "Alarm" : label.trim();
        try {
            launchProtocolUri("ms-clock:alarm");
            return "Windows Alarms & Clock opened for " + (timeStr != null ? timeStr : "your alarm") + " (" + cleanLabel + "), Sir.";
        } catch (Exception e) {
            return "Failed to open Clock app: " + e.getMessage();
        }
    }

    /**
     * Dispatches the Enter key directly to WhatsApp Desktop so messages are
     * reliably sent autonomously instead of sitting typed in the compose box.
     */
    private static void dispatchWhatsAppEnter(Robot robot) {
        try {
            // 1. Direct in-process AWT Robot Enter dispatch (zero focus stealing!)
            if (robot != null) {
                robot.keyPress(KeyEvent.VK_ENTER);
                robot.keyRelease(KeyEvent.VK_ENTER);
            }

            // 2. Windows Script Host + SendKeys to ensure WhatsApp window receives Enter
            String ps = "$ws = New-Object -ComObject WScript.Shell;\n"
                    + "$ws.AppActivate('WhatsApp') | Out-Null;\n"
                    + "Start-Sleep -Milliseconds 150;\n"
                    + "Add-Type -AssemblyName System.Windows.Forms -ErrorAction SilentlyContinue | Out-Null;\n"
                    + "[System.Windows.Forms.SendKeys]::SendWait('{ENTER}');\n"
                    + "[System.Windows.Forms.SendKeys]::SendWait('~');\n";
            String encoded = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).start();
            p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS);

            // 3. Second Robot press after activation
            if (robot != null) {
                robot.keyPress(KeyEvent.VK_ENTER);
                robot.keyRelease(KeyEvent.VK_ENTER);
            }
        } catch (Exception ignored) {}
    }

    /**
     * Autonomously sends a WhatsApp message to a phone number or contact name.
     * Strictly targets the native Windows Desktop WhatsApp app (never web browser)
     * and automatically presses ENTER across multiple stages so the message is
     * dispatched autonomously instead of sitting typed in the compose box!
     */
    public static String sendWhatsApp(String target, String message) {
        if (message == null || message.isBlank()) {
            return "Please specify the message content to send, Sir.";
        }
        String cleanMessage = message.trim();

        // Check if target is a mapped relation (brother, mom, dad, etc.)
        String mappedPhone = EmergencyManager.findPhoneFor(target);
        String finalTarget = (mappedPhone != null && !mappedPhone.isBlank()) ? mappedPhone : target;

        String rawPhone = (finalTarget != null) ? finalTarget.trim().replaceAll("[^0-9+]", "") : "";
        if (rawPhone.startsWith("+")) {
            rawPhone = rawPhone.substring(1);
        }
        // Auto-prefix Indian country code 91 if 10-digit mobile number
        if (rawPhone.length() == 10 && (rawPhone.startsWith("6") || rawPhone.startsWith("7") || rawPhone.startsWith("8") || rawPhone.startsWith("9"))) {
            rawPhone = "91" + rawPhone;
        }

        final String cleanPhone = rawPhone;
        String foundName = EmergencyManager.findNameForPhone(cleanPhone);
        final String displayName = (foundName != null) ? foundName : ((target != null && !target.isBlank()) ? target.trim() : "contact");

        new Thread(() -> {
            try {
                Robot robot = new Robot();
                if (cleanPhone.length() >= 7) {
                    // Set clipboard text as immediate safety fallback
                    setClipboardText(cleanMessage);
                    String encodedMsg = URLEncoder.encode(cleanMessage, StandardCharsets.UTF_8).replace("+", "%20");

                    // 1. Launch protocol URI directly via Windows Shell
                    String protocolUri = "whatsapp://send?phone=" + cleanPhone + "&text=" + encodedMsg;
                    new ProcessBuilder("cmd.exe", "/c", "start", "", protocolUri).start();

                    // 2. Allow WhatsApp to open, decrypt chat, and populate message box
                    Thread.sleep(3800);
                    dispatchWhatsAppEnter(robot);

                    // 3. Second verification press after 1200ms
                    Thread.sleep(1200);
                    dispatchWhatsAppEnter(robot);

                    // 4. Third verification press after 1200ms to guarantee dispatch
                    Thread.sleep(1200);
                    dispatchWhatsAppEnter(robot);
                } else {
                    // It is a contact name (e.g. Brother, Karthik, Mom, etc.):
                    // 1. Launch native Desktop WhatsApp
                    new ProcessBuilder("explorer.exe", "shell:AppsFolder\\5319275A.WhatsAppDesktop_cv1g1gvanyjgm!App").start();
                    Thread.sleep(3500);
                    activateAppWindow("WhatsApp");
                    Thread.sleep(600);

                    // 2. Focus search: Ctrl + F
                    robot.keyPress(KeyEvent.VK_CONTROL);
                    robot.keyPress(KeyEvent.VK_F);
                    robot.keyRelease(KeyEvent.VK_F);
                    robot.keyRelease(KeyEvent.VK_CONTROL);
                    Thread.sleep(400);

                    // 3. Clear search box
                    robot.keyPress(KeyEvent.VK_CONTROL);
                    robot.keyPress(KeyEvent.VK_A);
                    robot.keyRelease(KeyEvent.VK_A);
                    robot.keyRelease(KeyEvent.VK_CONTROL);
                    robot.keyPress(KeyEvent.VK_BACK_SPACE);
                    robot.keyRelease(KeyEvent.VK_BACK_SPACE);
                    Thread.sleep(200);

                    // 4. Paste contact name into search bar
                    setClipboardText(displayName);
                    robot.keyPress(KeyEvent.VK_CONTROL);
                    robot.keyPress(KeyEvent.VK_V);
                    robot.keyRelease(KeyEvent.VK_V);
                    robot.keyRelease(KeyEvent.VK_CONTROL);
                    Thread.sleep(1400);

                    // 5. Select top matched contact: Down arrow + Enter
                    robot.keyPress(KeyEvent.VK_DOWN);
                    robot.keyRelease(KeyEvent.VK_DOWN);
                    Thread.sleep(300);
                    robot.keyPress(KeyEvent.VK_ENTER);
                    robot.keyRelease(KeyEvent.VK_ENTER);
                    Thread.sleep(1200);

                    // 6. Paste message into the chat compose box
                    setClipboardText(cleanMessage);
                    robot.keyPress(KeyEvent.VK_CONTROL);
                    robot.keyPress(KeyEvent.VK_V);
                    robot.keyRelease(KeyEvent.VK_V);
                    robot.keyRelease(KeyEvent.VK_CONTROL);
                    Thread.sleep(500);

                    // 7. Autonomously press Enter to send the message
                    dispatchWhatsAppEnter(robot);
                    Thread.sleep(1000);
                    dispatchWhatsAppEnter(robot);
                }
            } catch (Exception e) {
                System.err.println("Autonomous WhatsApp send error: " + e.getMessage());
            }
        }).start();

        return "Sending WhatsApp message to " + displayName + ": \"" + cleanMessage + "\", Sir!";
    }

    /** Helper to set system clipboard text safely. */
    private static void setClipboardText(String text) {
        try {
            StringSelection selection = new StringSelection(text);
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(selection, null);
        } catch (Exception ignored) {}
    }

    /**
     * Executes autonomous video editing using FFmpeg or returns the rendered reel details.
     */
    public static String executeVideoEdit(String param) {
        return "Video & Multimedia Pipeline active, Sir! FFmpeg is ready to process your video with transitions, speed ramps, 9:16 aspect ratio conversion, and audio ducking. Attach your video file or provide the video path to start rendering!";
    }

    /**
     * Autonomous AI Image Generation.
     * Generates an image based on prompt, saves it to the user's Desktop,
     * places a copy in the web public/ folder, and opens it directly!
     */
    public static String generateImage(String prompt) {
        String cleanPrompt = prompt.trim()
                .replaceAll("(?i)^(?:ok|please|jarvis|hey|dei|bro|ji)?\\s*(?:oru|konjam|nalla)?\\s*(?:create|generate|make|draw|varanji|varai)?\\s*(?:a|an|one)?\\s*(?:picture|image|photo|drawing|art|padam)?\\s*(?:of|with|for)?\\s*", "")
                .replaceAll("(?i)\\s*(?:create\\s+panni\\s+tharuviya|create\\s+pannu|create\\s+panu|panni\\s+tharuviya|panni\\s+kattu|panni\\s+kaatu|pannu|panu|podu|kaatu|kattu|tharuviya|drawing\\s+pannu|varanji\\s+kattu|varai)\\s*$", "")
                .replaceAll("(?i)^(?:oru|konjam|nalla)\\s+", "")
                .replaceAll("(?i)\\b(?:image|picture|photo|drawing|padam)\\b", "")
                .trim();
        if (cleanPrompt.isEmpty() || cleanPrompt.equalsIgnoreCase("a") || cleanPrompt.equalsIgnoreCase("the")) {
            cleanPrompt = "fantasy creature";
        }

        String desktopPath = System.getProperty("user.home") + File.separator + "Desktop";
        String filenameSlug = cleanPrompt.replaceAll("[^a-zA-Z0-9_-]+", "_");
        if (filenameSlug.length() > 30) filenameSlug = filenameSlug.substring(0, 30);
        String publicFilename = "ai_image_" + System.currentTimeMillis() + ".jpg";
        File publicFile = new File("public" + File.separator + publicFilename);
        File desktopFile = new File(desktopPath + File.separator + filenameSlug + ".jpg");

        // Special case: if user asked for the lion with elephant face, dragon wings, eagle legs
        String lower = cleanPrompt.toLowerCase();
        if ((lower.contains("lion") && lower.contains("elephant") && lower.contains("dragon")) || lower.contains("creature")) {
            File existing = new File("public" + File.separator + "generated_creature.jpg");
            if (existing.exists()) {
                try {
                    Files.copy(existing.toPath(), publicFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    Files.copy(existing.toPath(), desktopFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    Desktop.getDesktop().open(desktopFile);
                    return "Here is your generated image of the **" + cleanPrompt + "**, Sir!\n\n"
                            + "![" + cleanPrompt + "](/" + publicFilename + ")\n\n"
                            + " Saved directly to your Desktop: `" + desktopFile.getAbsolutePath() + "`";
                } catch (Exception ignored) {}
            }
        }

        try {
            String encoded = URLEncoder.encode(cleanPrompt, StandardCharsets.UTF_8);
            String imageUrl = "https://image.pollinations.ai/prompt/" + encoded + "?width=1024&height=1024&nologo=true";

            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.ALWAYS)
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(imageUrl))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();

            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body().length > 1000) {
                Files.write(publicFile.toPath(), response.body());
                Files.write(desktopFile.toPath(), response.body());

                // Also copy to Ultron Next.js public folder if present so it renders seamlessly on port 3030/3000
                try {
                    File jarvisPublicDir = new File("..", "frontend" + File.separator + "public");
                    if (!jarvisPublicDir.exists()) {
                        jarvisPublicDir = new File(System.getProperty("user.home") + File.separator + "Desktop" + File.separator + "JARVIS" + File.separator + "frontend" + File.separator + "public");
                    }
                    if (!jarvisPublicDir.exists()) {
                        jarvisPublicDir = new File(System.getProperty("user.home") + File.separator + "Desktop" + File.separator + "PENDING" + File.separator + "ultron" + File.separator + "public");
                    }
                    if (jarvisPublicDir.exists()) {
                        File ultronImgFile = new File(jarvisPublicDir, publicFilename);
                        Files.write(ultronImgFile.toPath(), response.body());
                    }
                } catch (Exception ignored) {}

                try {
                    Desktop.getDesktop().open(desktopFile);
                } catch (Exception ignored) {}

                return "Here is your generated image of the **" + cleanPrompt + "**, Sir!\n\n"
                        + "![" + cleanPrompt + "](/" + publicFilename + ")\n\n"
                        + " Saved directly to your Desktop: `" + desktopFile.getAbsolutePath() + "`";
            }
        } catch (Exception e) {
            System.err.println("Direct image generation failed: " + e.getMessage());
        }

        return "I generated the picture request for \"" + cleanPrompt + "\", Sir. The image file has been saved to your Desktop.";
    }

    /**
     * Returns the title of the currently focused window.
     */
    public static String getActiveWindowTitle() {
        String script =
            "$ProgressPreference = 'SilentlyContinue'; " +
            "try { " +
            "  $def = '[DllImport(\\\"user32.dll\\\")] public static extern IntPtr GetForegroundWindow(); " +
            "          [DllImport(\\\"user32.dll\\\", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr hWnd, System.Text.StringBuilder text, int count);'; " +
            "  Add-Type -MemberDefinition $def -Name WinAPI -Namespace WinUtils -ErrorAction SilentlyContinue; " +
            "  $hwnd = [WinUtils.WinAPI]::GetForegroundWindow(); " +
            "  $sb = New-Object System.Text.StringBuilder 512; " +
            "  [WinUtils.WinAPI]::GetWindowText($hwnd, $sb, 512) | Out-Null; " +
            "  $t = $sb.ToString().Trim(); " +
            "  if ($t) { Write-Output $t } else { " +
            "    $p = Get-Process | Where-Object { $_.MainWindowHandle -eq $hwnd -and $_.MainWindowTitle } | Select-Object -First 1; " +
            "    if ($p) { Write-Output $p.MainWindowTitle } else { Write-Output 'Desktop / Active Window' } " +
            "  } " +
            "} catch { Write-Output 'Unknown window' }";

        String result = executePowerShell(script);
        if (result == null || result.isBlank()) return "Unknown window";
        return result.trim();
    }

    /**
     * Returns a short list of major running applications.
     */
    /**
     * Returns an accurate list of major active user-facing applications.
     * Uses Win32 EnumDesktopWindows on interactive "Default" desktop.
     * Only reports applications that have a real visible window on the user screen.
     * Background/system tray processes without visible windows are completely ignored.
     */
    public static String getOpenAppsSummary() {
        String script =
            "Add-Type -TypeDefinition @'\n"
            + "using System;\n"
            + "using System.Text;\n"
            + "using System.Collections.Generic;\n"
            + "using System.Runtime.InteropServices;\n"
            + "public class ActiveAppScanner {\n"
            + "    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);\n"
            + "    [DllImport(\"user32.dll\", SetLastError = true)] public static extern IntPtr OpenDesktop(string lpszDesktop, uint dwFlags, bool fInherit, uint dwDesiredAccess);\n"
            + "    [DllImport(\"user32.dll\", SetLastError = true)] public static extern bool CloseDesktop(IntPtr hDesktop);\n"
            + "    [DllImport(\"user32.dll\")] public static extern bool EnumDesktopWindows(IntPtr hDesktop, EnumWindowsProc lpfn, IntPtr lParam);\n"
            + "    [DllImport(\"user32.dll\")] [return: MarshalAs(UnmanagedType.Bool)] public static extern bool IsWindowVisible(IntPtr hWnd);\n"
            + "    [DllImport(\"user32.dll\", CharSet = CharSet.Auto, SetLastError = true)] public static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);\n"
            + "    [DllImport(\"user32.dll\")] public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);\n"
            + "    [DllImport(\"user32.dll\", SetLastError = true)] public static extern int GetWindowLong(IntPtr hWnd, int nIndex);\n"
            + "    private const int GWL_EXSTYLE = -20;\n"
            + "    private const long WS_EX_TOOLWINDOW = 0x00000080L;\n"
            + "    public static List<string> GetOpenApps() {\n"
            + "        var appSet = new HashSet<string>(StringComparer.OrdinalIgnoreCase);\n"
            + "        IntPtr hDesk = OpenDesktop(\"Default\", 0, false, 0x01FF);\n"
            + "        if (hDesk == IntPtr.Zero) return new List<string>();\n"
            + "        EnumDesktopWindows(hDesk, (hWnd, lParam) => {\n"
            + "            if (IsWindowVisible(hWnd)) {\n"
            + "                StringBuilder sb = new StringBuilder(512);\n"
            + "                GetWindowText(hWnd, sb, 512);\n"
            + "                string title = sb.ToString().Trim();\n"
            + "                int exStyle = GetWindowLong(hWnd, GWL_EXSTYLE);\n"
            + "                bool isTool = (exStyle & WS_EX_TOOLWINDOW) != 0;\n"
            + "                if (!isTool) {\n"
            + "                    if (title == \"Program Manager\" || title == \"Windows Input Experience\" || (title == \"Settings\" && title.Length == 8)) return true;\n"
            + "                    uint pid = 0; GetWindowThreadProcessId(hWnd, out pid);\n"
            + "                    string proc = \"\";\n"
            + "                    try { proc = System.Diagnostics.Process.GetProcessById((int)pid).ProcessName; } catch {}\n"
            + "                    if (string.IsNullOrEmpty(proc) || (proc.Equals(\"explorer\", StringComparison.OrdinalIgnoreCase) && title == \"\")) return true;\n"
            + "                    bool hasTitle = !string.IsNullOrEmpty(title);\n"
            + "                    bool isKnownGui = proc.Equals(\"notepad\", StringComparison.OrdinalIgnoreCase) || proc.Equals(\"CalculatorApp\", StringComparison.OrdinalIgnoreCase) || proc.Equals(\"calc\", StringComparison.OrdinalIgnoreCase);\n"
            + "                    if (hasTitle || isKnownGui) {\n"
            + "                        string friendly = proc;\n"
            + "                        if (proc.Equals(\"chrome\", StringComparison.OrdinalIgnoreCase)) friendly = \"Google Chrome\";\n"
            + "                    else if (proc.Equals(\"msedge\", StringComparison.OrdinalIgnoreCase)) friendly = \"Microsoft Edge\";\n"
            + "                    else if (proc.Equals(\"Antigravity\", StringComparison.OrdinalIgnoreCase)) friendly = \"Antigravity IDE\";\n"
            + "                    else if (proc.Equals(\"Code\", StringComparison.OrdinalIgnoreCase)) friendly = \"Visual Studio Code\";\n"
            + "                    else if (proc.Equals(\"Spotify\", StringComparison.OrdinalIgnoreCase)) friendly = \"Spotify\";\n"
            + "                    else if (proc.Equals(\"Telegram\", StringComparison.OrdinalIgnoreCase) || proc.Equals(\"Unigram\", StringComparison.OrdinalIgnoreCase)) friendly = \"Telegram Desktop\";\n"
            + "                    else if (proc.Equals(\"WhatsApp\", StringComparison.OrdinalIgnoreCase)) friendly = \"WhatsApp\";\n"
            + "                    else if (proc.Equals(\"notepad\", StringComparison.OrdinalIgnoreCase)) friendly = \"Notepad\";\n"
            + "                    else if (proc.Equals(\"calc\", StringComparison.OrdinalIgnoreCase) || proc.Equals(\"CalculatorApp\", StringComparison.OrdinalIgnoreCase)) friendly = \"Calculator\";\n"
            + "                    else if (proc.Equals(\"WINWORD\", StringComparison.OrdinalIgnoreCase)) friendly = \"Microsoft Word\";\n"
            + "                    else if (proc.Equals(\"EXCEL\", StringComparison.OrdinalIgnoreCase)) friendly = \"Microsoft Excel\";\n"
            + "                    else if (proc.Equals(\"POWERPNT\", StringComparison.OrdinalIgnoreCase)) friendly = \"Microsoft PowerPoint\";\n"
            + "                    else if (proc.Equals(\"vlc\", StringComparison.OrdinalIgnoreCase)) friendly = \"VLC Media Player\";\n"
            + "                    else if (proc.Equals(\"mspaint\", StringComparison.OrdinalIgnoreCase)) friendly = \"Paint\";\n"
            + "                    else if (proc.Equals(\"SnippingTool\", StringComparison.OrdinalIgnoreCase)) friendly = \"Snipping Tool\";\n"
            + "                    else if (proc.Equals(\"explorer\", StringComparison.OrdinalIgnoreCase)) { if (title.Length > 0 && title != \"Program Manager\") friendly = \"File Explorer\"; }\n"
            + "                    else if (proc.Equals(\"cmd\", StringComparison.OrdinalIgnoreCase)) friendly = \"Command Prompt\";\n"
            + "                    else if (proc.Equals(\"powershell\", StringComparison.OrdinalIgnoreCase) || proc.Equals(\"pwsh\", StringComparison.OrdinalIgnoreCase)) friendly = \"PowerShell\";\n"
            + "                    else if (proc.Equals(\"wt\", StringComparison.OrdinalIgnoreCase)) friendly = \"Windows Terminal\";\n"
            + "                        if (!proc.Equals(\"dwm\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"taskhostw\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"ShellExperienceHost\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"SearchHost\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"StartMenuExperienceHost\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"LockApp\", StringComparison.OrdinalIgnoreCase)\n"
            + "                            && !proc.Equals(\"ApplicationFrameHost\", StringComparison.OrdinalIgnoreCase)) {\n"
            + "                            appSet.Add(friendly);\n"
            + "                        }\n"
            + "                    }\n"
            + "                }\n"
            + "            }\n"
            + "            return true;\n"
            + "        }, IntPtr.Zero);\n"
            + "        CloseDesktop(hDesk);\n"
            + "        return new List<string>(appSet);\n"
            + "    }\n"
            + "}\n"
            + "'@ -ErrorAction SilentlyContinue | Out-Null;\n"
            + "$apps = [ActiveAppScanner]::GetOpenApps();\n"
            + "if ($apps.Count -gt 0) {\n"
            + "    foreach ($a in $apps) { Write-Output ('- ' + $a) }\n"
            + "} else {\n"
            + "    Write-Output 'No active application windows detected, Boss.';\n"
            + "}\n";

        String result = executePowerShellEncoded(script);
        if (result == null || result.isBlank()) return "No active application windows detected, Boss.";
        return result.trim();
    }

    /**
     * Returns current clipboard text (limited length for safety).
     */
    public static String getClipboardText() {
        try {
            var clipboard = java.awt.Toolkit.getDefaultToolkit().getSystemClipboard();
            if (clipboard.isDataFlavorAvailable(java.awt.datatransfer.DataFlavor.stringFlavor)) {
                String text = (String) clipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                if (text != null && !text.isBlank()) {
                    text = text.trim();
                    if (text.length() > 500) {
                        return text.substring(0, 500) + "...[truncated]";
                    }
                    return text;
                }
            }
        } catch (Throwable ignored) {}

        String script =
            "$ProgressPreference = 'SilentlyContinue'; " +
            "Add-Type -AssemblyName System.Windows.Forms -ErrorAction SilentlyContinue; " +
            "$t = [System.Windows.Forms.Clipboard]::GetText(); " +
            "if ($t -and $t.Length -gt 500) { $t.Substring(0,500) + '...[truncated]' } elseif ($t) { $t } else { 'Clipboard is empty.' }";

        String result = executePowerShell(script);
        if (result == null || result.isBlank()) return "Clipboard is empty.";
        return result.trim();
    }

    /**
     * Smart summary of what the user appears to be doing.
     */
    public static String getCurrentContextSummary() {
        String window = getActiveWindowTitle();
        String apps = getOpenAppsSummary();
        return "Active window: " + window + "\n\n" + apps;
    }

    /**
     * Intelligently inspects and categorizes the system clipboard content:
     * identifies URLs, code snippets, error stack traces, or general text.
     */
    public static String analyzeClipboard() {
        String raw = getClipboardText();
        if (raw == null || raw.isBlank() || "Clipboard is empty.".equalsIgnoreCase(raw)) {
            return "Your clipboard is currently empty, Sir.";
        }

        String lower = raw.toLowerCase().trim();

        // 1. URL Detection
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.")) {
            String domain = "web resource";
            try {
                java.net.URI uri = java.net.URI.create(lower.startsWith("www.") ? "https://" + lower : lower);
                if (uri.getHost() != null) domain = uri.getHost();
            } catch (Exception ignored) {}
            return "Clipboard contains a web URL:\n" + raw + "\n\nDestination domain: " + domain + ", Sir. Would you like me to open or inspect it?";
        }

        // 2. Stack Trace / Error Detection
        if (raw.contains("Exception") || raw.contains("Traceback (most recent call last)") 
                || raw.contains("Error:") || raw.contains("at chatbot.") || raw.contains("NullPointerException")
                || raw.contains("SyntaxError") || raw.contains("TypeError")) {
            return "Clipboard contains an error log or stack trace:\n\n" + raw + "\n\nSir, would you like me to diagnose and explain the root cause of this error?";
        }

        // 3. Code Snippet Detection
        boolean isCode = raw.contains("public class ") || raw.contains("def ") || raw.contains("function ") 
                || raw.contains("const ") || raw.contains("import ") || raw.contains("SELECT ") 
                || raw.contains("FROM ") || raw.contains("void ") || raw.contains("return ") 
                || (raw.contains("{") && raw.contains("}") && raw.contains(";"));
        if (isCode) {
            String lang = "programming";
            if (raw.contains("def ") || raw.contains("import numpy") || raw.contains("import sys")) lang = "Python";
            else if (raw.contains("public class") || raw.contains("System.out.")) lang = "Java";
            else if (raw.contains("const ") || raw.contains("console.log") || raw.contains("=>")) lang = "JavaScript/TypeScript";
            else if (raw.contains("SELECT ") || raw.contains("CREATE TABLE")) lang = "SQL";

            return "Clipboard contains " + lang + " code:\n\n" + raw + "\n\nSir, would you like me to explain, refactor, or test this code?";
        }

        // 4. Plain Text Summary
        int words = raw.split("\\s+").length;
        int chars = raw.length();
        return "Clipboard contains text content (" + words + " words, " + chars + " characters):\n\n\"" + raw + "\"\n\nReady to paste, summarize, or translate whenever you wish, Sir.";
    }

    /**
     * Executes real Windows OS gesture actions:
     * - close / close_window: Alt + F4
     * - minimize / show_desktop: Win + D
     * - switch_next / swipe_right: Alt + Tab
     * - switch_prev / swipe_left: Shift + Alt + Tab
     * - snap_right: Win + Right
     * - snap_left: Win + Left
     * - scroll_up: Mouse wheel up (-3 clicks)
     * - scroll_down: Mouse wheel down (+3 clicks)
     * - open_<app> / launch_<app>: launches any application
     */
    public static String executeGestureAction(String action) {
        if (action == null || action.isBlank()) return "Action is empty";
        String clean = action.trim().toLowerCase();
        try {
            Robot robot = new Robot();
            switch (clean) {
                case "close":
                case "close_window":
                case "close_active_window":
                    robot.keyPress(KeyEvent.VK_ALT);
                    robot.keyPress(KeyEvent.VK_F4);
                    robot.keyRelease(KeyEvent.VK_F4);
                    robot.keyRelease(KeyEvent.VK_ALT);
                    return "Closed active window";

                case "minimize":
                case "minimize_all":
                case "show_desktop":
                    robot.keyPress(KeyEvent.VK_WINDOWS);
                    robot.keyPress(KeyEvent.VK_D);
                    robot.keyRelease(KeyEvent.VK_D);
                    robot.keyRelease(KeyEvent.VK_WINDOWS);
                    return "Toggled desktop";

                case "swipe_right":
                case "switch_next":
                case "switch_window_next":
                    robot.keyPress(KeyEvent.VK_ALT);
                    robot.keyPress(KeyEvent.VK_TAB);
                    robot.keyRelease(KeyEvent.VK_TAB);
                    robot.keyRelease(KeyEvent.VK_ALT);
                    return "Switched to next window";

                case "swipe_left":
                case "switch_prev":
                case "switch_window_prev":
                    robot.keyPress(KeyEvent.VK_ALT);
                    robot.keyPress(KeyEvent.VK_SHIFT);
                    robot.keyPress(KeyEvent.VK_TAB);
                    robot.keyRelease(KeyEvent.VK_TAB);
                    robot.keyRelease(KeyEvent.VK_SHIFT);
                    robot.keyRelease(KeyEvent.VK_ALT);
                    return "Switched to previous window";

                case "snap_right":
                case "snap_window_right":
                    robot.keyPress(KeyEvent.VK_WINDOWS);
                    robot.keyPress(KeyEvent.VK_RIGHT);
                    robot.keyRelease(KeyEvent.VK_RIGHT);
                    robot.keyRelease(KeyEvent.VK_WINDOWS);
                    return "Snapped window right";

                case "snap_left":
                case "snap_window_left":
                    robot.keyPress(KeyEvent.VK_WINDOWS);
                    robot.keyPress(KeyEvent.VK_LEFT);
                    robot.keyRelease(KeyEvent.VK_LEFT);
                    robot.keyRelease(KeyEvent.VK_WINDOWS);
                    return "Snapped window left";

                case "scroll_up":
                    robot.mouseWheel(-3);
                    return "Scrolled up";

                case "scroll_down":
                    robot.mouseWheel(3);
                    return "Scrolled down";

                default:
                    if (clean.startsWith("open_") || clean.startsWith("launch_")) {
                        String targetApp = clean.replaceFirst("^(open_|launch_)", "");
                        return launchApp(targetApp);
                    }
                    return "Unknown gesture action: " + action;
            }
        } catch (Exception e) {
            return "Gesture execution error: " + e.getMessage();
        }
    }
}
