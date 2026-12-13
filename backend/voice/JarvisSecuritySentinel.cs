using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace Jarvis
{
    static class SecuritySentinel
    {
        [DllImport("user32.dll")]
        static extern bool GetLastInputInfo(ref LASTINPUTINFO plii);

        [DllImport("user32.dll")]
        static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll", CharSet = CharSet.Auto, SetLastError = true)]
        static extern int GetWindowText(IntPtr hWnd, StringBuilder lpString, int nMaxCount);

        [DllImport("user32.dll")]
        static extern bool LockWorkStation();

        [StructLayout(LayoutKind.Sequential)]
        struct LASTINPUTINFO
        {
            public uint cbSize;
            public uint dwTime;
        }

        private static readonly string baseBackendDir = @"C:\Users\ELCOT\Desktop\JARVIS\backend";
        private static readonly string tempDir = Path.Combine(baseBackendDir, "temp");
        private static readonly string pendingDir = Path.Combine(tempDir, "pending_alerts");
        private static readonly string tokenFile = Path.Combine(baseBackendDir, "telegram_token.txt");
        private static readonly string ownerFile = Path.Combine(baseBackendDir, "telegram_owner.txt");
        private static readonly string offsetFile = Path.Combine(baseBackendDir, "telegram_last_offset.txt");
        private static readonly string logFile = Path.Combine(tempDir, "security_alerts.log");
        private static readonly string authFlagFile = Path.Combine(tempDir, "authorized_access.flag");
        private static readonly string faceAuthScript = Path.Combine(baseBackendDir, "voice", "face_auth.py");
        private static readonly string embeddingsPath = Path.Combine(baseBackendDir, "data", "private", "owner_face_embeddings.json");
        private static readonly string defaultOwnerChatId = ""; // Fail closed if telegram_owner.txt is missing

        private static readonly object cameraLock = new object();
        private static readonly object logLock = new object();
        private static readonly object authLock = new object();

        private static DateTime lastAlertTime = DateTime.MinValue;
        private static DateTime lastSensitiveTriggerTime = DateTime.MinValue;
        private static DateTime lastOwnerVerifiedAt = DateTime.MinValue;
        private static DateTime lastBackendStartAttempt = DateTime.MinValue;
        private static readonly object backendBootLock = new object();
        private static bool wasIdle = false;
        private static volatile bool isWorkstationLocked = false;

        private static string ResolveFfmpegPath()
        {
            string hardcoded = @"C:\Users\ELCOT\AppData\Local\Microsoft\WinGet\Packages\Gyan.FFmpeg.Shared_Microsoft.Winget.Source_8wekyb3d8bbwe\ffmpeg-9.0.1-full_build-shared\bin\ffmpeg.exe";
            if (File.Exists(hardcoded)) return hardcoded;
            return "ffmpeg.exe";
        }

        private static string ResolvePythonPath()
        {
            string hardcoded = @"C:\Users\ELCOT\AppData\Local\Programs\Python\Python311\python.exe";
            if (File.Exists(hardcoded)) return hardcoded;
            return "python.exe";
        }

        private static void LogLine(string msg)
        {
            try
            {
                lock (logLock)
                {
                    File.AppendAllText(logFile, string.Format("[{0}] {1}\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), msg));
                }
            }
            catch { }
        }

        private static void SafeDelete(string path)
        {
            try
            {
                if (!string.IsNullOrEmpty(path) && File.Exists(path))
                {
                    File.Delete(path);
                }
            }
            catch { }
        }

        private static string GetOwnerChatId()
        {
            try
            {
                if (File.Exists(ownerFile))
                {
                    string val = File.ReadAllText(ownerFile).Trim();
                    long parsed;
                    if (long.TryParse(val, out parsed) && parsed > 0)
                    {
                        return val;
                    }
                }
            }
            catch { }
            return defaultOwnerChatId;
        }

        static bool IsAccessAuthorized()
        {
            try
            {
                lock (authLock)
                {
                    return File.Exists(authFlagFile);
                }
            }
            catch { return false; }
        }

        static void GrantAccessAuthorization(string source)
        {
            try
            {
                lock (authLock)
                {
                    EnsureDirectories();
                    File.WriteAllText(authFlagFile, "AUTHORIZED (" + source + ") at " + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"));
                }
                lastOwnerVerifiedAt = DateTime.Now;
                LogLine("Surveillance paused via " + source);
            }
            catch { }
        }

        static void RevokeAccessAuthorization(string reason)
        {
            try
            {
                lock (authLock)
                {
                    if (File.Exists(authFlagFile))
                    {
                        File.Delete(authFlagFile);
                    }
                }
                lastOwnerVerifiedAt = DateTime.MinValue;
                LogLine("Authorization reset: " + reason);
            }
            catch { }
        }

        static uint GetIdleMs()
        {
            LASTINPUTINFO lii = new LASTINPUTINFO();
            lii.cbSize = (uint)Marshal.SizeOf(lii);
            if (GetLastInputInfo(ref lii))
            {
                return (uint)Environment.TickCount - lii.dwTime;
            }
            return 0;
        }

        static string GetActiveWindowTitle()
        {
            try
            {
                IntPtr hwnd = GetForegroundWindow();
                if (hwnd == IntPtr.Zero) return "Desktop";
                StringBuilder sb = new StringBuilder(256);
                if (GetWindowText(hwnd, sb, 256) > 0)
                {
                    string t = sb.ToString().Trim();
                    if (!string.IsNullOrEmpty(t)) return t;
                }
            }
            catch { }
            return "Desktop";
        }

        static bool IsSensitiveAccess(string windowTitle, out string reason)
        {
            reason = "";
            if (string.IsNullOrEmpty(windowTitle)) return false;
            string lower = windowTitle.ToLower();

            if (lower == "desktop" || lower == "program manager" || lower == "windows default lock screen" || lower.Length < 3
                || lower.Contains("jarvissecuritysentinel"))
            {
                return false;
            }

            // 1. Whitelisted Safe Activities
            if (lower.Contains("youtube") || lower.Contains("spotify") || lower.Contains("vlc") ||
                lower.Contains("netflix") || lower.Contains("prime video") || lower.Contains("hotstar") ||
                lower.Contains("media player") || lower.Contains("filmora") || lower.Contains("music") ||
                lower.Contains("movie") || lower.Contains("song") || lower.Contains("video") ||
                lower.Contains("chrome - new tab") || lower.Contains("google search"))
            {
                return false;
            }

            // 2. Sensitive File Explorer & Folders
            if (lower.Contains("file explorer") || lower.Contains("this pc") || lower.Contains("my computer") ||
                lower.Contains("downloads") || lower.Contains("documents") ||
                (lower.Contains("desktop") && lower.Contains("explorer")) || lower.Contains("local disk") ||
                lower.Contains("(c:)") || lower.Contains("(d:)") || lower.Contains("c:\\") || lower.Contains("d:\\") ||
                lower.Contains("projects") || lower.Contains("jarvis") || lower.Contains("secret") ||
                lower.Contains("passwords") || lower.Contains("private") || lower.Contains("extracting") ||
                lower.Contains("winrar") || lower.Contains("7-zip"))
            {
                reason = "File / Folder Exploration";
                return true;
            }

            // 3. System Administration & Terminal Tools
            if (lower.Contains("command prompt") || lower.Contains("cmd.exe") ||
                lower.Contains("windows powershell") || lower.Contains("powershell") ||
                lower.Contains("terminal") || lower.Contains("registry editor") ||
                lower.Contains("regedit") || lower.Contains("task manager") ||
                lower.Contains("device manager") || lower.Contains("system configuration"))
            {
                reason = "Terminal or System Configuration Tool";
                return true;
            }

            // 4. Code & Text Editors accessing sensitive project files
            if ((lower.Contains("visual studio code") || lower.Contains("notepad") || lower.Contains("sublime") || lower.Contains("pycharm")) &&
                (lower.Contains(".env") || lower.Contains("jarvis") || lower.Contains("password") || lower.Contains("token") || lower.Contains("key") || lower.Contains("secret") || lower.Contains("config") || lower.Contains(".git")))
            {
                reason = "Accessing Secret / Project File";
                return true;
            }

            return false;
        }

        static bool IsCameraClosedOrDark(string photoPath)
        {
            try
            {
                if (!File.Exists(photoPath) || new FileInfo(photoPath).Length < 2500) return true;
                using (Bitmap bmp = new Bitmap(photoPath))
                {
                    int stepX = Math.Max(1, bmp.Width / 20);
                    int stepY = Math.Max(1, bmp.Height / 20);
                    long totalLum = 0;
                    int count = 0;
                    for (int x = 0; x < bmp.Width; x += stepX)
                    {
                        for (int y = 0; y < bmp.Height; y += stepY)
                        {
                            Color c = bmp.GetPixel(x, y);
                            totalLum += (long)(0.299 * c.R + 0.587 * c.G + 0.114 * c.B);
                            count++;
                        }
                    }
                    if (count == 0) return true;
                    double avgLum = (double)totalLum / count;
                    return avgLum < 8.0;
                }
            }
            catch { return true; }
        }

        static void EnsureDirectories()
        {
            try
            {
                if (!Directory.Exists(tempDir)) Directory.CreateDirectory(tempDir);
                if (!Directory.Exists(pendingDir)) Directory.CreateDirectory(pendingDir);
            }
            catch { }
        }

        // ==================== OWNER FACE VERIFICATION ====================
        static bool VerifyFaceWithPython(string photoPath, out string statusJson)
        {
            statusJson = "";
            try
            {
                if (!File.Exists(faceAuthScript) || !File.Exists(embeddingsPath))
                {
                    statusJson = "NO_FACE_MODEL";
                    return false;
                }

                ProcessStartInfo psi = new ProcessStartInfo
                {
                    FileName = ResolvePythonPath(),
                    Arguments = string.Format("\"{0}\" verify \"{1}\" --embeddings \"{2}\"", faceAuthScript, photoPath, embeddingsPath),
                    UseShellExecute = false,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    CreateNoWindow = true
                };

                using (Process p = Process.Start(psi))
                {
                    string stdout = p.StandardOutput.ReadToEnd();
                    p.WaitForExit(8000);
                    if (!p.HasExited)
                    {
                        try { p.Kill(); } catch { }
                        statusJson = "FACE_VERIFY_TIMEOUT";
                        return false;
                    }
                    statusJson = (stdout ?? "").Trim();
                    return p.ExitCode == 0;
                }
            }
            catch (Exception ex)
            {
                statusJson = "FACE_VERIFY_ERR:" + ex.Message;
                return false;
            }
        }

        /// <summary>
        /// Captures 1st webcam frame and checks against enrolled owner face.
        /// If face matches owner: deletes temp photo immediately and returns true (caller suppresses alert).
        /// If face mismatches or is blurred/missing: does one quick retry frame after 450ms; if still unmatched,
        /// keeps the frame at keptCamPhoto and returns false so alert dispatches.
        /// </summary>
        static bool IsOwnerPresentInWebcam(string prefix, out string keptCamPhoto, out bool camDark, out string faceDiag)
        {
            string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss_fff");
            string frame1 = Path.Combine(tempDir, prefix + "_" + stamp + "_1.jpg");
            keptCamPhoto = null;
            camDark = false;
            faceDiag = "";

            CaptureWebcam(frame1);
            camDark = IsCameraClosedOrDark(frame1);
            if (!camDark)
            {
                if (VerifyFaceWithPython(frame1, out faceDiag))
                {
                    SafeDelete(frame1);
                    lastOwnerVerifiedAt = DateTime.Now;
                    return true;
                }

                // One quick retry after 450ms to filter transient motion blur while typing/turning head
                Thread.Sleep(450);
                string frame2 = Path.Combine(tempDir, prefix + "_" + stamp + "_2.jpg");
                CaptureWebcam(frame2);
                if (!IsCameraClosedOrDark(frame2))
                {
                    string diag2;
                    if (VerifyFaceWithPython(frame2, out diag2))
                    {
                        SafeDelete(frame1);
                        SafeDelete(frame2);
                        lastOwnerVerifiedAt = DateTime.Now;
                        faceDiag = diag2;
                        return true;
                    }
                    faceDiag = diag2;
                    SafeDelete(frame1);
                    keptCamPhoto = frame2;
                    return false;
                }
                SafeDelete(frame2);
            }
            else
            {
                faceDiag = "CAMERA_DARK_OR_COVERED";
            }

            if (File.Exists(frame1) && new FileInfo(frame1).Length > 2000)
            {
                keptCamPhoto = frame1;
            }
            else
            {
                SafeDelete(frame1);
            }
            return false;
        }

        [STAThread]
        static void Main(string[] args)
        {
            ServicePointManager.SecurityProtocol = SecurityProtocolType.Tls12;
            EnsureDirectories();

            // 1. On-Demand Check Mode (--check)
            if (args != null && args.Length > 0 && Array.Exists(args, a => string.Equals(a, "--check", StringComparison.OrdinalIgnoreCase)))
            {
                PerformOnDemandCheck();
                return;
            }

            // 2. Main Persistent Daemon Mode
            try
            {
                bool isLogonOrStartup = false;
                if (args != null && args.Length > 0)
                {
                    foreach (string a in args)
                    {
                        if (string.Equals(a, "--logon", StringComparison.OrdinalIgnoreCase) ||
                            string.Equals(a, "--startup", StringComparison.OrdinalIgnoreCase))
                        {
                            isLogonOrStartup = true;
                        }
                    }
                }

                uint uptimeMs = (uint)Environment.TickCount;
                if (uptimeMs < 900000)
                {
                    isLogonOrStartup = true;
                }

                bool createdNew;
                using (Mutex mutex = new Mutex(true, "JarvisSecuritySentinel_SingleInstance", out createdNew))
                {
                    if (!createdNew)
                    {
                        return;
                    }

                    LogLine(string.Format("Jarvis Security Sentinel started with Owner Face Gate (uptime: {0}m, isLogon: {1}).",
                        uptimeMs / 60000, isLogonOrStartup));

                    // Any logon/startup, shutdown, signout, or fresh boot always re-arms face verification gate
                    // (handles Windows Fast Startup shutdown and Sign-out where TickCount uptime stays > 15m)
                    lastOwnerVerifiedAt = DateTime.MinValue;
                    lastAlertTime = DateTime.MinValue;
                    if ((isLogonOrStartup || uptimeMs < 900000) && IsAccessAuthorized())
                    {
                        RevokeAccessAuthorization("Logon / boot after shutdown, restart, or signout");
                    }

                    // Startup check on system power-on / sign-in / restart (face-verified first)
                    // Also auto-boot full JARVIS ChatbotServer on logon if port 5000 is not already up
                    if (isLogonOrStartup)
                    {
                        Thread autoBootBackend = new Thread(() =>
                        {
                            Thread.Sleep(2000);
                            StartBackendProcess();
                        });
                        autoBootBackend.IsBackground = true;
                        autoBootBackend.Start();
                    }

                    if (!IsAccessAuthorized())
                    {
                        Thread startupAlertThread = new Thread(() =>
                        {
                            Thread.Sleep(3500);
                            if (!IsAccessAuthorized())
                            {
                                TriggerSecurityAlert("Workstation Powered On / Signed In");
                            }
                        });
                        startupAlertThread.IsBackground = true;
                        startupAlertThread.Start();
                    }

                    // Revoke authorization on Windows shutdown / restart / logoff
                    SystemEvents.SessionEnding += (sender, e) =>
                    {
                        lastOwnerVerifiedAt = DateTime.MinValue;
                        lastAlertTime = DateTime.MinValue;
                        RevokeAccessAuthorization("Workstation shutting down, restarting, or signing out");
                    };

                    // Re-verify face on sleep/hibernate resume
                    SystemEvents.PowerModeChanged += (sender, e) =>
                    {
                        if (e.Mode == PowerModes.Suspend)
                        {
                            lastOwnerVerifiedAt = DateTime.MinValue;
                            lastAlertTime = DateTime.MinValue;
                            RevokeAccessAuthorization("Workstation suspending");
                        }
                        else if (e.Mode == PowerModes.Resume)
                        {
                            lastOwnerVerifiedAt = DateTime.MinValue;
                            lastAlertTime = DateTime.MinValue;
                            if (!IsAccessAuthorized())
                            {
                                Thread resumeThread = new Thread(() =>
                                {
                                    Thread.Sleep(2500);
                                    if (!isWorkstationLocked && !IsAccessAuthorized())
                                    {
                                        TriggerSecurityAlert("Workstation Resumed from Sleep");
                                    }
                                });
                                resumeThread.IsBackground = true;
                                resumeThread.Start();
                            }
                        }
                    };

                    // Windows Session Lock / Unlock / Logon / Signout Listener
                    SystemEvents.SessionSwitch += (sender, e) =>
                    {
                        if (e.Reason == SessionSwitchReason.SessionUnlock || e.Reason == SessionSwitchReason.SessionLogon)
                        {
                            isWorkstationLocked = false;
                            wasIdle = false;
                            lastOwnerVerifiedAt = DateTime.MinValue;
                            lastAlertTime = DateTime.MinValue;
                            string evtLabel = (e.Reason == SessionSwitchReason.SessionLogon)
                                ? "Workstation Signed In"
                                : "Workstation Unlocked";
                            Thread unlockThread = new Thread(() =>
                            {
                                Thread.Sleep(1200);
                                if (!isWorkstationLocked && !IsAccessAuthorized())
                                {
                                    TriggerSecurityAlert(evtLabel);
                                }
                            });
                            unlockThread.IsBackground = true;
                            unlockThread.Start();
                        }
                        else if (e.Reason == SessionSwitchReason.SessionLock || e.Reason == SessionSwitchReason.SessionLogoff)
                        {
                            isWorkstationLocked = (e.Reason == SessionSwitchReason.SessionLock);
                            lastOwnerVerifiedAt = DateTime.MinValue;
                            lastAlertTime = DateTime.MinValue;
                            RevokeAccessAuthorization(e.Reason == SessionSwitchReason.SessionLogoff
                                ? "Workstation signed out"
                                : "Workstation locked");
                        }
                    };

                    // Idle Watcher Thread (> 15 minutes idle triggers fresh face check on resume)
                    Thread idleThread = new Thread(() =>
                    {
                        while (true)
                        {
                            try
                            {
                                Thread.Sleep(5000);
                                uint idleMs = GetIdleMs();
                                if (idleMs > 900000)
                                {
                                    wasIdle = true;
                                }
                                else if (wasIdle && idleMs < 3000 && !isWorkstationLocked)
                                {
                                    wasIdle = false;
                                    lastOwnerVerifiedAt = DateTime.MinValue;
                                    if (!IsAccessAuthorized())
                                    {
                                        TriggerSecurityAlert("Activity Detected After Long Idle (>15 mins)");
                                    }
                                }
                            }
                            catch { }
                        }
                    });
                    idleThread.IsBackground = true;
                    idleThread.Start();

                    // Smart Sensitive File & Folder Access Watchdog Thread
                    Thread sensitiveAccessThread = new Thread(() =>
                    {
                        string lastAlertedWindow = "";
                        DateTime lastAlertTimeForWindow = DateTime.MinValue;

                        while (true)
                        {
                            try
                            {
                                Thread.Sleep(2500);

                                if (!isWorkstationLocked && !IsAccessAuthorized())
                                {
                                    // If owner's face already matched within the last 90s while unlocked, avoid spamming webcam
                                    if ((DateTime.Now - lastOwnerVerifiedAt).TotalSeconds < 90)
                                    {
                                        continue;
                                    }
                                    // Global 20s cooldown between sensitive checks so rapid folder clicks don't queue captures
                                    if ((DateTime.Now - lastSensitiveTriggerTime).TotalSeconds < 20)
                                    {
                                        continue;
                                    }

                                    string currentWin = GetActiveWindowTitle();
                                    string reason;
                                    if (IsSensitiveAccess(currentWin, out reason))
                                    {
                                        if (currentWin != lastAlertedWindow || (DateTime.Now - lastAlertTimeForWindow).TotalSeconds > 180)
                                        {
                                            lastAlertedWindow = currentWin;
                                            lastAlertTimeForWindow = DateTime.Now;
                                            lastSensitiveTriggerTime = DateTime.Now;
                                            TriggerSensitiveFileAlert(currentWin, reason);
                                        }
                                    }
                                }
                            }
                            catch { }
                        }
                    });
                    sensitiveAccessThread.IsBackground = true;
                    sensitiveAccessThread.Start();

                    // Telegram Fallback Command Poller (ONLY active when Java ChatbotServer port 5000 is offline)
                    Thread telegramCommandThread = new Thread(TelegramOfflineCommandLoop);
                    telegramCommandThread.IsBackground = true;
                    telegramCommandThread.Start();

                    // Offline Queue Sync + 24/7 Backend Keepalive Watchdog Thread
                    Thread offlineSyncThread = new Thread(() =>
                    {
                        int loopCount = 0;
                        while (true)
                        {
                            try
                            {
                                Thread.Sleep(25000);
                                loopCount++;
                                FlushPendingAlertsQueue();
                                // Keep ChatbotServer online 24/7 whenever port 5000 drops
                                if (!IsPortOpen("127.0.0.1", 5000, 400))
                                {
                                    StartBackendProcess();
                                }
                            }
                            catch { }
                        }
                    });
                    offlineSyncThread.IsBackground = true;
                    offlineSyncThread.Start();

                    Application.Run();
                }
            }
            catch (Exception ex)
            {
                LogLine("Sentinel Top-Level Exception: " + ex.Message);
            }
        }

        private static void StartBackendProcess()
        {
            try
            {
                lock (backendBootLock)
                {
                    if (IsPortOpen("127.0.0.1", 5000, 300)) return;
                    if ((DateTime.Now - lastBackendStartAttempt).TotalSeconds < 45) return;
                    lastBackendStartAttempt = DateTime.Now;
                }
                ProcessStartInfo psi = new ProcessStartInfo
                {
                    FileName = "java",
                    Arguments = "-Xms32m -Xmx384m -cp \"out;src/main/resources;lib/*\" chatbot.ChatbotServer",
                    WorkingDirectory = baseBackendDir,
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                Process.Start(psi);
                LogLine("Started JARVIS ChatbotServer via Sentinel 24/7 watchdog / boot.");
            }
            catch (Exception ex)
            {
                LogLine("Failed to start JARVIS backend: " + ex.Message);
            }
        }

        // ==================== OFFLINE TELEGRAM POLLING ====================
        static bool IsPortOpen(string host, int port, int timeoutMs)
        {
            try
            {
                using (TcpClient client = new TcpClient())
                {
                    IAsyncResult ar = client.BeginConnect(host, port, null, null);
                    bool ok = ar.AsyncWaitHandle.WaitOne(timeoutMs);
                    if (!ok) return false;
                    client.EndConnect(ar);
                    return true;
                }
            }
            catch { return false; }
        }

        static long LoadOffset()
        {
            try
            {
                if (File.Exists(offsetFile))
                {
                    long v;
                    if (long.TryParse(File.ReadAllText(offsetFile).Trim(), out v) && v > 0)
                    {
                        return v;
                    }
                }
            }
            catch { }
            return 0;
        }

        static void SaveOffset(long offset)
        {
            try
            {
                File.WriteAllText(offsetFile, offset.ToString());
            }
            catch { }
        }

        static bool IsTrustCommand(string lower)
        {
            return lower == "it's me" || lower == "its me" || lower == "it is me" || lower == "this is me"
                || lower == "naan than" || lower == "naan dhaan" || lower == "naan thaan"
                || lower == "me" || lower == "that's me" || lower == "thats me"
                || lower == "/allow" || lower == "/trust"
                || lower.Contains("it's me") || lower.Contains("its me")
                || lower.Contains("naan than") || lower.Contains("naan dhaan") || lower.Contains("naan thaan")
                || lower.Contains("avan access") || lower.Contains("access pannikalam")
                || lower.Contains("access pannatum") || lower.Contains("use pannikalam")
                || lower.Contains("allow access") || lower.Contains("trust user")
                || lower.Contains("stop surveillance") || lower.Contains("surveillance stop")
                || lower.Contains("surveillance off") || lower.Contains("stop alerts") || lower.Contains("stop photos");
        }

        static void TelegramOfflineCommandLoop()
        {
            while (true)
            {
                try
                {
                    Thread.Sleep(5000);
                    // Only poll Telegram if ChatbotServer (port 5000) is NOT running
                    if (IsPortOpen("127.0.0.1", 5000, 300))
                    {
                        continue;
                    }

                    string token = GetTelegramToken();
                    if (string.IsNullOrEmpty(token)) continue;
                    string ownerId = GetOwnerChatId();
                    if (string.IsNullOrEmpty(ownerId)) continue;
                    long offset = LoadOffset() + 1;

                    string url = string.Format("https://api.telegram.org/bot{0}/getUpdates?timeout=5&offset={1}", token, offset);
                    string json = HttpGet(url, 9000);
                    if (string.IsNullOrEmpty(json) || !json.Contains("\"update_id\"")) continue;

                    // Re-check port 5000 right before acting in case ChatbotServer just booted
                    if (IsPortOpen("127.0.0.1", 5000, 200)) continue;

                    ProcessTelegramUpdatesJson(token, ownerId, json);
                }
                catch { }
            }
        }

        static void ProcessTelegramUpdatesJson(string token, string ownerId, string json)
        {
            MatchCollection uidMatches = Regex.Matches(json, "\"update_id\"\\s*:\\s*(\\d+)");
            if (uidMatches.Count == 0) return;

            for (int i = 0; i < uidMatches.Count; i++)
            {
                int start = uidMatches[i].Index;
                int end = (i + 1 < uidMatches.Count) ? uidMatches[i + 1].Index : json.Length;
                string block = json.Substring(start, end - start);

                long uid;
                if (!long.TryParse(uidMatches[i].Groups[1].Value, out uid)) continue;

                long currentSaved = LoadOffset();
                if (uid > currentSaved) SaveOffset(uid);

                // Extract chat.id and from.id strictly (private chat from verified owner only)
                Match chatMatch = Regex.Match(block, "\"chat\"\\s*:\\s*\\{[^}]*\"id\"\\s*:\\s*(-?\\d+)");
                Match fromMatch = Regex.Match(block, "\"from\"\\s*:\\s*\\{[^}]*\"id\"\\s*:\\s*(-?\\d+)");
                Match textMatch = Regex.Match(block, "\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

                if (!chatMatch.Success || !fromMatch.Success || !textMatch.Success) continue;

                string chatIdStr = chatMatch.Groups[1].Value;
                string fromIdStr = fromMatch.Groups[1].Value;
                long chatIdVal;
                if (!long.TryParse(chatIdStr, out chatIdVal) || chatIdVal <= 0) continue;
                if (chatIdStr != ownerId || fromIdStr != ownerId)
                {
                    LogLine("Rejected non-owner or group Telegram command from chat=" + chatIdStr + ", from=" + fromIdStr);
                    continue;
                }

                string rawText = Regex.Unescape(textMatch.Groups[1].Value).Trim();
                string lower = rawText.ToLowerInvariant();
                Match dateMatch = Regex.Match(block, "\"date\"\\s*:\\s*(\\d+)");
                if (dateMatch.Success)
                {
                    long msgDateSec;
                    if (long.TryParse(dateMatch.Groups[1].Value, out msgDateSec) && msgDateSec > 0)
                    {
                        long nowSec = (long)(DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalSeconds;
                        bool isAction = lower == "/lock" || lower == "lock" || lower == "lock system" || lower == "lock pc"
                            || lower == "/resume" || lower == "/start" || lower == "/startbackend" || IsTrustCommand(lower);
                        if (isAction && (nowSec - msgDateSec) > 120)
                        {
                            LogLine("Ignored stale offline Telegram command (>" + (nowSec - msgDateSec) + "s old): " + rawText);
                            continue;
                        }
                    }
                }
                LogLine("Offline Sentinel Telegram command from Owner: " + rawText);

                if (IsTrustCommand(lower))
                {
                    GrantAccessAuthorization("Telegram command '" + rawText + "'");
                    SendTelegramText(token, ownerId, "Ok Boss, surveillance alerts paused. Reply '/resume' anytime to re-enable.");
                }
                else if (lower == "/resume" || lower.Contains("resume surveillance") || lower.Contains("surveillance resume")
                    || lower.Contains("start surveillance") || lower.Contains("surveillance on"))
                {
                    RevokeAccessAuthorization("Telegram /resume");
                    SendTelegramText(token, ownerId, "Surveillance reactivated, Boss. Unknown face alerts armed.");
                }
                else if (lower == "/check" || lower == "check" || lower == "/intruder"
                    || lower == "show me" || lower == "show" || lower == "who is there"
                    || lower == "who is using" || lower == "send photo" || lower == "photo" || lower == "pic"
                    || lower.Contains("user photo") || lower.Contains("yaaru iru") || lower.Contains("vera yaaro")
                    || lower.Contains("photo eduthu"))
                {
                    ThreadPool.QueueUserWorkItem(_ => PerformOnDemandCheck());
                }
                else if (lower == "/lock" || lower == "lock" || lower == "lock system" || lower == "lock pc")
                {
                    SendTelegramText(token, ownerId, "Locking workstation now, Boss.");
                    LockWorkStation();
                }
                else if (lower == "/start" || lower == "/startbackend" || lower == "start backend" || lower == "start jarvis")
                {
                    StartBackendProcess();
                    SendTelegramText(token, ownerId, "Starting JARVIS Java backend now, Boss. Full AI mode will be ready in a few seconds.");
                }
                else
                {
                    SendTelegramText(token, ownerId,
                        "Hey Boss! I am in offline Security Sentinel mode right now (full JARVIS Java backend is offline). "
                        + "Available commands here: 'show me', '/check', '/lock', '/resume', '/start', or 'it's me'. Reply '/start' to boot the JARVIS backend remotely.");
                }
            }
        }

        // ==================== ON-DEMAND CHECK (--check) ====================
        private static void PerformOnDemandCheck()
        {
            try
            {
                uint idleMs = GetIdleMs();
                uint idleSec = idleMs / 1000;
                string activeWin = GetActiveWindowTitle();
                string timeStr = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss");
                string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss");

                string camPhoto = Path.Combine(tempDir, "check_cam_" + stamp + ".jpg");
                string screenPhoto = Path.Combine(tempDir, "check_screen_" + stamp + ".png");

                CaptureWebcam(camPhoto);
                bool dark = IsCameraClosedOrDark(camPhoto);
                string faceDiag = "";
                bool isOwner = !dark && VerifyFaceWithPython(camPhoto, out faceDiag);

                CaptureDesktopScreen(screenPhoto);

                bool isCurrentlyActive = idleSec < 90 && !isWorkstationLocked;
                string ownerNote = dark ? " (Notice: Camera closed/dark)" : (isOwner ? " (Face: OWNER VERIFIED)" : " (Face: UNRECOGNIZED / NOT MATCHED)");
                string statusHeadline = isCurrentlyActive
                    ? "YES Boss, someone is ACTIVELY USING your laptop right now!" + ownerNote
                    : string.Format("NO Boss, no one is using your laptop right now. It has been idle for {0} minutes.", idleSec / 60);

                string reportText = string.Format("{0}\nActive Window: {1}\nLast User Input: {2}s ago\nTime: {3}",
                    statusHeadline, activeWin, idleSec, timeStr);

                string token = GetTelegramToken();
                string chatId = GetOwnerChatId();
                if (!string.IsNullOrEmpty(token) && !string.IsNullOrEmpty(chatId))
                {
                    string telegramCaption = string.Format("INTRUDER & USAGE CHECK, Boss! - Status: {0}{1} - Active App: {2} - Time: {3}",
                        isCurrentlyActive ? "ACTIVE NOW" : "IDLE", ownerNote, activeWin, timeStr);

                    if (File.Exists(camPhoto) && !dark && new FileInfo(camPhoto).Length > 2000)
                    {
                        SendTelegramPhoto(token, chatId, camPhoto, telegramCaption);
                    }

                    if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                    {
                        string screenCaption = string.Format("Current screen view: {0} (App: {1})", timeStr, activeWin);
                        SendTelegramPhoto(token, chatId, screenPhoto, screenCaption);
                    }
                }

                SafeDelete(camPhoto);
                SafeDelete(screenPhoto);

                string finalMsg = reportText + "\nLive check sent to your Telegram, Boss.";
                try { File.WriteAllText(Path.Combine(tempDir, "check_result.txt"), finalMsg); } catch { }
                Console.WriteLine(finalMsg);
            }
            catch (Exception ex)
            {
                string errMsg = "Could not complete usage check: " + ex.Message;
                try { File.WriteAllText(Path.Combine(tempDir, "check_result.txt"), errMsg); } catch { }
                Console.WriteLine(errMsg);
            }
        }

        // ==================== SENSITIVE FILE ACCESS ALERT ====================
        private static void TriggerSensitiveFileAlert(string windowTitle, string reason)
        {
            if (IsAccessAuthorized()) return;

            ThreadPool.QueueUserWorkItem((state) =>
            {
                try
                {
                    string keptCam;
                    bool dark;
                    string faceDiag;
                    if (IsOwnerPresentInWebcam("sensitive_cam", out keptCam, out dark, out faceDiag))
                    {
                        LogLine(string.Format("OWNER VERIFIED on Sensitive Access ({0}): '{1}' -> alert suppressed ({2}).",
                            reason, windowTitle, faceDiag));
                        return;
                    }
                    if (dark)
                    {
                        LogLine(string.Format("Camera closed/dark during Sensitive Access ({0}): '{1}' -> alert suppressed.",
                            reason, windowTitle));
                        SafeDelete(keptCam);
                        return;
                    }

                    string timeStr = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss");
                    string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss");
                    string screenPhoto = Path.Combine(tempDir, "sensitive_screen_" + stamp + ".png");

                    LogLine(string.Format("UNRECOGNIZED FACE / CAMERA BLOCKED on Sensitive Access: {0} ({1}) diag={2}",
                        windowTitle, reason, faceDiag));

                    CaptureDesktopScreen(screenPhoto);

                    string token = GetTelegramToken();
                    string chatId = GetOwnerChatId();
                    if (!string.IsNullOrEmpty(token) && !string.IsNullOrEmpty(chatId))
                    {
                        string faceSummary = dark ? "Camera covered/dark" : "Face did NOT match Owner";
                        string captionCam = string.Format("SENSITIVE FILE ACCESS ALERT, Boss! - {0} - Trigger: {1} - Target: '{2}' - Time: {3} - Device: Laptop (ELCOT)",
                            faceSummary, reason, windowTitle, timeStr);
                        string captionScreen = string.Format("Screen capture of accessed files: '{0}' at {1} - Say 'it's me' or 'ok avan access pannikalam' to pause, or '/lock' to lock.",
                            windowTitle, timeStr);

                        if (!string.IsNullOrEmpty(keptCam) && File.Exists(keptCam) && !dark && new FileInfo(keptCam).Length > 2000)
                        {
                            SendTelegramPhoto(token, chatId, keptCam, captionCam);
                        }

                        if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                        {
                            SendTelegramPhoto(token, chatId, screenPhoto, captionScreen);
                        }
                    }

                    SafeDelete(keptCam);
                    SafeDelete(screenPhoto);
                }
                catch (Exception ex)
                {
                    LogLine("Sensitive alert error: " + ex.Message);
                }
            });
        }

        // ==================== SECURITY INTRUDER ALERT (UNLOCK / LOGON) ====================
        private static void TriggerSecurityAlert(string triggerReason)
        {
            if (IsAccessAuthorized()) return;

            if ((DateTime.Now - lastAlertTime).TotalSeconds < 20)
            {
                return;
            }
            lastAlertTime = DateTime.Now;

            ThreadPool.QueueUserWorkItem((state) =>
            {
                try
                {
                    string keptCam;
                    bool dark;
                    string faceDiag;
                    string timeStr = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss");
                    if (IsOwnerPresentInWebcam("intruder_cam", out keptCam, out dark, out faceDiag))
                    {
                        LogLine(string.Format("OWNER VERIFIED on {0} -> sending single confirmation ({1}).", triggerReason, faceDiag));
                        string tokenOk = GetTelegramToken();
                        string chatIdOk = GetOwnerChatId();
                        string okText = string.Format(
                            "System ON / Active, Boss. Event: {0} at {1}. Owner face verified (follow-up alerts suppressed while it's you).",
                            triggerReason, timeStr);
                        bool sent = false;
                        if (!string.IsNullOrEmpty(tokenOk) && !string.IsNullOrEmpty(chatIdOk))
                        {
                            for (int attempt = 1; attempt <= 3 && !sent; attempt++)
                            {
                                sent = SendTelegramText(tokenOk, chatIdOk, okText);
                                if (!sent && attempt < 3) Thread.Sleep(2000);
                            }
                        }
                        if (!sent)
                        {
                            QueueOfflineAlert(triggerReason, timeStr, "", "", okText);
                        }
                        return;
                    }

                    if (dark)
                    {
                        LogLine(string.Format("Camera closed/dark on {0} ({1}) -> alert suppressed as requested.", triggerReason, faceDiag));
                        SafeDelete(keptCam);
                        return;
                    }

                    string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss");
                    string screenPhoto = Path.Combine(tempDir, "intruder_screen_" + stamp + ".png");

                    LogLine(string.Format("ALERT TRIGGERED (Face Mismatch): {0} diag={1}", triggerReason, faceDiag));

                    CaptureDesktopScreen(screenPhoto);

                    string token = GetTelegramToken();
                    string chatId = GetOwnerChatId();
                    string faceNote = "Face did NOT match Owner.";
                    string captionCam = string.Format("SECURITY ALERT, Boss! - Trigger: {0} - {1} - Time: {2} - Device: Laptop (ELCOT)",
                        triggerReason, faceNote, timeStr);

                    if (!string.IsNullOrEmpty(token) && !string.IsNullOrEmpty(chatId))
                    {
                        bool camSent = false;
                        if (!string.IsNullOrEmpty(keptCam) && File.Exists(keptCam) && !dark && new FileInfo(keptCam).Length > 2000)
                        {
                            camSent = SendTelegramPhoto(token, chatId, keptCam, captionCam);
                        }

                        bool screenSent = false;
                        if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                        {
                            string captionScreen = string.Format("Current screen display at {0} ({1}) - Reply 'it's me' to pause or '/lock' to lock.", timeStr, triggerReason);
                            screenSent = SendTelegramPhoto(token, chatId, screenPhoto, captionScreen);
                        }

                        if (!camSent && !screenSent)
                        {
                            QueueOfflineAlert(triggerReason, timeStr, keptCam, screenPhoto, captionCam);
                            return; // Keep files until offline queue flushes them
                        }

                        SafeDelete(keptCam);
                        SafeDelete(screenPhoto);
                    }
                    else
                    {
                        QueueOfflineAlert(triggerReason, timeStr, keptCam, screenPhoto, captionCam);
                    }
                }
                catch (Exception ex)
                {
                    LogLine("Alert dispatch exception: " + ex.Message);
                }
            });
        }

        // ==================== CAPTURE HELPERS ====================
        private static void CaptureWebcam(string outputPath)
        {
            lock (cameraLock)
            {
                try
                {
                    string ffmpegBin = ResolveFfmpegPath();
                    ProcessStartInfo psiCam = new ProcessStartInfo
                    {
                        FileName = ffmpegBin,
                        Arguments = string.Format("-y -f dshow -video_size 1280x720 -i video=\"HP True Vision HD Camera\" -vframes 1 -q:v 2 \"{0}\"", outputPath),
                        UseShellExecute = false,
                        CreateNoWindow = true
                    };
                    using (Process p = Process.Start(psiCam))
                    {
                        p.WaitForExit(5000);
                        if (!p.HasExited)
                        {
                            try { p.Kill(); } catch { }
                        }
                    }
                }
                catch (Exception ex)
                {
                    LogLine("Webcam error: " + ex.Message);
                }
            }
        }

        private static void CaptureDesktopScreen(string outputPath)
        {
            try
            {
                Thread.Sleep(250);
                int width = Screen.PrimaryScreen.Bounds.Width;
                int height = Screen.PrimaryScreen.Bounds.Height;
                using (Bitmap bmp = new Bitmap(width, height))
                using (Graphics g = Graphics.FromImage(bmp))
                {
                    g.CopyFromScreen(0, 0, 0, 0, new Size(width, height));
                    bmp.Save(outputPath, ImageFormat.Png);
                }
            }
            catch
            {
                try
                {
                    string screenCapExe = Path.Combine(baseBackendDir, "voice", "ScreenCapture.exe");
                    if (File.Exists(screenCapExe))
                    {
                        ProcessStartInfo psiScreen = new ProcessStartInfo
                        {
                            FileName = screenCapExe,
                            Arguments = string.Format("\"{0}\"", outputPath),
                            UseShellExecute = false,
                            CreateNoWindow = true
                        };
                        using (Process p = Process.Start(psiScreen))
                        {
                            p.WaitForExit(3000);
                        }
                    }
                }
                catch { }
            }
        }

        // ==================== OFFLINE QUEUE VAULT & SYNC ====================
        private static void QueueOfflineAlert(string trigger, string time, string camPhoto, string screenPhoto, string caption)
        {
            try
            {
                EnsureDirectories();
                string queueEntryFile = Path.Combine(pendingDir, "alert_" + DateTime.Now.ToString("yyyyMMdd_HHmmss_fff") + ".txt");
                string content = string.Format("TRIGGER={0}\nTIME={1}\nCAM={2}\nSCREEN={3}\nCAPTION={4}\n",
                    trigger, time, camPhoto ?? "", screenPhoto ?? "", caption ?? "");
                File.WriteAllText(queueEntryFile, content);
                LogLine(string.Format("[OFFLINE VAULT] Stored queued alert locally: {0}", trigger));
            }
            catch { }
        }

        private static void FlushPendingAlertsQueue()
        {
            try
            {
                if (!Directory.Exists(pendingDir)) return;
                string[] files = Directory.GetFiles(pendingDir, "*.txt");
                if (files.Length == 0) return;

                string token = GetTelegramToken();
                string chatId = GetOwnerChatId();
                if (string.IsNullOrEmpty(token) || string.IsNullOrEmpty(chatId)) return;

                string ping = HttpGet(string.Format("https://api.telegram.org/bot{0}/getMe", token), 4000);
                if (string.IsNullOrEmpty(ping) || !ping.Contains("\"ok\":true")) return;

                LogLine(string.Format("Internet active. Flushing {0} offline alerts to Telegram.", files.Length));

                foreach (string f in files)
                {
                    try
                    {
                        string[] lines = File.ReadAllLines(f);
                        string time = "", cam = "", screen = "", caption = "";

                        foreach (string l in lines)
                        {
                            if (l.StartsWith("TIME=")) time = l.Substring(5);
                            else if (l.StartsWith("CAM=")) cam = l.Substring(4);
                            else if (l.StartsWith("SCREEN=")) screen = l.Substring(7);
                            else if (l.StartsWith("CAPTION=")) caption = l.Substring(8);
                        }

                        if (caption.IndexOf("Camera shutter", StringComparison.OrdinalIgnoreCase) >= 0
                                || caption.IndexOf("obscured", StringComparison.OrdinalIgnoreCase) >= 0)
                        {
                            SafeDelete(cam);
                            SafeDelete(screen);
                            File.Delete(f);
                            continue;
                        }

                        string syncCaption = string.Format("[OFFLINE SYNC ALERT, Boss!] (Captured while offline at {0}) - {1}", time, caption);

                        bool sentCam = false;
                        if (!string.IsNullOrEmpty(cam) && File.Exists(cam) && !IsCameraClosedOrDark(cam))
                        {
                            sentCam = SendTelegramPhoto(token, chatId, cam, syncCaption);
                        }

                        bool sentScreen = false;
                        if (!string.IsNullOrEmpty(screen) && File.Exists(screen))
                        {
                            string scrCap = string.Format("[OFFLINE SYNC SCREEN] Screen capture taken while offline at {0}", time);
                            sentScreen = SendTelegramPhoto(token, chatId, screen, scrCap);
                        }

                        if (!sentCam && !sentScreen && !string.IsNullOrEmpty(caption))
                        {
                            SendTelegramText(token, chatId, "[OFFLINE SYNC] " + caption);
                        }

                        SafeDelete(cam);
                        SafeDelete(screen);
                        File.Delete(f);
                    }
                    catch { }
                }
            }
            catch { }
        }

        // ==================== TELEGRAM DISPATCH ====================
        private static string GetTelegramToken()
        {
            try
            {
                if (File.Exists(tokenFile))
                {
                    return File.ReadAllText(tokenFile).Trim();
                }
            }
            catch { }
            return "";
        }

        private static string HttpGet(string url, int timeoutMs)
        {
            try
            {
                HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
                req.Method = "GET";
                req.Timeout = timeoutMs;
                req.ReadWriteTimeout = timeoutMs;
                using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                using (StreamReader sr = new StreamReader(resp.GetResponseStream(), Encoding.UTF8))
                {
                    return sr.ReadToEnd();
                }
            }
            catch { return null; }
        }

        private static bool SendTelegramText(string token, string chatId, string text)
        {
            try
            {
                string url = string.Format("https://api.telegram.org/bot{0}/sendMessage", token);
                string body = "chat_id=" + Uri.EscapeDataString(chatId) + "&text=" + Uri.EscapeDataString(text);
                byte[] bytes = Encoding.UTF8.GetBytes(body);
                HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
                req.Method = "POST";
                req.ContentType = "application/x-www-form-urlencoded";
                req.ContentLength = bytes.Length;
                req.Timeout = 8000;
                using (Stream os = req.GetRequestStream())
                {
                    os.Write(bytes, 0, bytes.Length);
                }
                using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                {
                    return resp.StatusCode == HttpStatusCode.OK;
                }
            }
            catch { return false; }
        }

        private static bool SendTelegramPhoto(string token, string chatId, string photoPath, string caption)
        {
            string cleanCaption = (caption ?? "").Replace("\r\n", " - ").Replace("\n", " - ");
            string boundary = "----JarvisBoundary" + DateTime.Now.Ticks.ToString("x");
            string url = string.Format("https://api.telegram.org/bot{0}/sendPhoto", token);

            for (int attempt = 1; attempt <= 3; attempt++)
            {
                try
                {
                    byte[] fileBytes = File.ReadAllBytes(photoPath);
                    string ext = Path.GetExtension(photoPath).ToLowerInvariant();
                    string contentType = (ext == ".png") ? "image/png" : "image/jpeg";

                    using (MemoryStream ms = new MemoryStream())
                    {
                        WriteFormField(ms, boundary, "chat_id", chatId);
                        WriteFormField(ms, boundary, "caption", cleanCaption);

                        string fileHeader = string.Format("--{0}\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"{1}\"\r\nContent-Type: {2}\r\n\r\n",
                            boundary, Path.GetFileName(photoPath), contentType);
                        byte[] headerBytes = Encoding.UTF8.GetBytes(fileHeader);
                        ms.Write(headerBytes, 0, headerBytes.Length);
                        ms.Write(fileBytes, 0, fileBytes.Length);

                        byte[] footer = Encoding.UTF8.GetBytes("\r\n--" + boundary + "--\r\n");
                        ms.Write(footer, 0, footer.Length);

                        byte[] payload = ms.ToArray();
                        HttpWebRequest req = (HttpWebRequest)WebRequest.Create(url);
                        req.Method = "POST";
                        req.ContentType = "multipart/form-data; boundary=" + boundary;
                        req.ContentLength = payload.Length;
                        req.Timeout = 12000;
                        req.ReadWriteTimeout = 12000;

                        using (Stream reqStream = req.GetRequestStream())
                        {
                            reqStream.Write(payload, 0, payload.Length);
                        }

                        using (HttpWebResponse resp = (HttpWebResponse)req.GetResponse())
                        {
                            if (resp.StatusCode == HttpStatusCode.OK)
                            {
                                LogLine("Dispatched to Telegram: " + Path.GetFileName(photoPath));
                                return true;
                            }
                        }
                    }
                }
                catch { }

                Thread.Sleep(2000);
            }
            return false;
        }

        private static void WriteFormField(MemoryStream ms, string boundary, string name, string value)
        {
            string field = string.Format("--{0}\r\nContent-Disposition: form-data; name=\"{1}\"\r\n\r\n{2}\r\n", boundary, name, value);
            byte[] b = Encoding.UTF8.GetBytes(field);
            ms.Write(b, 0, b.Length);
        }
    }
}
