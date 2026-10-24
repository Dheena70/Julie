using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Runtime.InteropServices;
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
        static extern int GetWindowText(IntPtr hWnd, System.Text.StringBuilder lpString, int nMaxCount);

        [StructLayout(LayoutKind.Sequential)]
        struct LASTINPUTINFO
        {
            public uint cbSize;
            public uint dwTime;
        }

        private static string tempDir = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp";
        private static string pendingDir = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\pending_alerts";
        private static string tokenFile = @"C:\Users\ELCOT\Desktop\JARVIS\backend\telegram_token.txt";
        private static string logFile = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\security_alerts.log";
        private static string authFlagFile = @"C:\Users\ELCOT\Desktop\JARVIS\backend\temp\authorized_access.flag";
        private static string defaultChatId = "1234567890";

        private static DateTime lastAlertTime = DateTime.MinValue;
        private static bool wasIdle = false;
        private static bool isWorkstationLocked = false;

        private static string ResolveFfmpegPath()
        {
            string hardcoded = @"C:\Users\ELCOT\AppData\Local\Microsoft\WinGet\Packages\Gyan.FFmpeg.Shared_Microsoft.Winget.Source_8wekyb3d8bbwe\ffmpeg-9.0.1-full_build-shared\bin\ffmpeg.exe";
            if (File.Exists(hardcoded)) return hardcoded;
            return "ffmpeg.exe";
        }

        static bool IsAccessAuthorized()
        {
            try
            {
                return File.Exists(authFlagFile);
            }
            catch { return false; }
        }

        static void RevokeAccessAuthorization()
        {
            try
            {
                if (File.Exists(authFlagFile))
                {
                    File.Delete(authFlagFile);
                }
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
                System.Text.StringBuilder sb = new System.Text.StringBuilder(256);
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

            // Ignore raw desktop wallpaper or system shells
            if (lower == "desktop" || lower == "program manager" || lower == "windows default lock screen" || lower.Length < 3)
            {
                return false;
            }

            // 1. Whitelisted Safe Activities (Casual media, YouTube, music, movies, videos) -> NEVER trigger!
            if (lower.Contains("youtube") || lower.Contains("spotify") || lower.Contains("vlc") ||
                lower.Contains("netflix") || lower.Contains("prime video") || lower.Contains("hotstar") ||
                lower.Contains("media player") || lower.Contains("filmora") || lower.Contains("music") ||
                lower.Contains("movie") || lower.Contains("song") || lower.Contains("video") ||
                lower.Contains("chrome - new tab") || lower.Contains("google search"))
            {
                return false;
            }

            // 2. Sensitive File Explorer & Secret Folders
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

        [STAThread]
        static void Main(string[] args)
        {
            EnsureDirectories();

            // 1. On-Demand Check Mode (--check) for Telegram queries like "is anyone using my system?"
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

                    File.AppendAllText(logFile, string.Format("[{0}] Jarvis Security Sentinel started successfully (uptime: {1}m, isLogon: {2}).\n",
                        DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), uptimeMs / 60000, isLogonOrStartup));

                    // Startup alert on system power-on / logon (guaranteed to fire on daemon launch)
                    if (!IsAccessAuthorized())
                    {
                        Thread startupAlertThread = new Thread(() =>
                        {
                            Thread.Sleep(3000);
                            if (!IsAccessAuthorized())
                            {
                                TriggerSecurityAlert("Workstation Powered On & Logged In with Password");
                            }
                        });
                        startupAlertThread.IsBackground = true;
                        startupAlertThread.Start();
                    }

                    // Windows Session Lock / Unlock / Logon Listener
                    SystemEvents.SessionSwitch += (sender, e) =>
                    {
                        if (e.Reason == SessionSwitchReason.SessionUnlock || e.Reason == SessionSwitchReason.SessionLogon)
                        {
                            isWorkstationLocked = false;
                            if (!IsAccessAuthorized())
                            {
                                TriggerSecurityAlert("Workstation Unlocked with Password");
                            }
                        }
                        else if (e.Reason == SessionSwitchReason.SessionLock)
                        {
                            isWorkstationLocked = true;
                            RevokeAccessAuthorization(); // Reset authorization when workstation is locked
                            File.AppendAllText(logFile, string.Format("[{0}] Workstation locked. Authorization reset.\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss")));
                        }
                    };

                    // Idle Watcher Thread (detects activity after being away for > 15 minutes)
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
                                else if (wasIdle && idleMs < 3000)
                                {
                                    wasIdle = false;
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
                    // Snaps photos ONLY when someone accesses secret files, folders, drives, or admin tools.
                    // IGNORES YouTube, movies, songs, casual media.
                    // STOPS completely if Boss said "ok avan access pannikalam".
                    Thread sensitiveAccessThread = new Thread(() =>
                    {
                        string lastAlertedWindow = "";
                        DateTime lastAlertTimeForWindow = DateTime.MinValue;

                        while (true)
                        {
                            try
                            {
                                Thread.Sleep(2500); // Poll every 2.5 seconds

                                if (!isWorkstationLocked && !IsAccessAuthorized())
                                {
                                    string currentWin = GetActiveWindowTitle();
                                    string reason;
                                    if (IsSensitiveAccess(currentWin, out reason))
                                    {
                                        if (currentWin != lastAlertedWindow || (DateTime.Now - lastAlertTimeForWindow).TotalSeconds > 180)
                                        {
                                            lastAlertedWindow = currentWin;
                                            lastAlertTimeForWindow = DateTime.Now;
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

                    // Offline Queue Sync Worker Thread (Checks every 25 seconds if internet is back to dispatch queued alerts)
                    Thread offlineSyncThread = new Thread(() =>
                    {
                        while (true)
                        {
                            try
                            {
                                Thread.Sleep(25000);
                                FlushPendingAlertsQueue();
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
                try
                {
                    File.AppendAllText(logFile, string.Format("[{0}] Sentinel Top-Level Exception: {1}\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), ex.Message));
                }
                catch { }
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

                // 1. Capture Webcam
                CaptureWebcam(camPhoto);
                bool dark = IsCameraClosedOrDark(camPhoto);

                // 2. Capture Screen
                CaptureDesktopScreen(screenPhoto);

                // 3. Evaluate Status
                bool isCurrentlyActive = idleSec < 90 && !isWorkstationLocked;
                string statusHeadline = isCurrentlyActive
                    ? "YES Boss, someone is ACTIVELY USING your laptop right now!"
                    : string.Format("NO Boss, no one is using your laptop right now. It has been idle for {0} minutes.", idleSec / 60);

                string camNote = dark ? " (Notice: Laptop camera appears physically closed or covered!)" : "";
                string reportText = string.Format("{0}\n• Active Window: {1}\n• Last User Input: {2}s ago\n• Time: {3}{4}",
                    statusHeadline, activeWin, idleSec, timeStr, camNote);

                // 4. Send to Telegram
                string token = GetTelegramToken();
                if (!string.IsNullOrEmpty(token))
                {
                    string telegramCaption = string.Format("INTRUDER & USAGE CHECK, Boss! - Status: {0} - Active App: {1} - Time: {2}{3}",
                        isCurrentlyActive ? "ACTIVE NOW" : "IDLE", activeWin, timeStr, camNote);

                    if (File.Exists(camPhoto) && !dark && new FileInfo(camPhoto).Length > 2000)
                    {
                        SendTelegramPhoto(token, defaultChatId, camPhoto, telegramCaption);
                    }

                    if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                    {
                        string screenCaption = string.Format("Current screen view: {0} (App: {1})", timeStr, activeWin);
                        SendTelegramPhoto(token, defaultChatId, screenPhoto, screenCaption);
                    }
                }

                string finalMsg = reportText + "\nLive photos sent directly to your Telegram, Boss.";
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
                    string timeStr = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss");
                    string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss");
                    string camPhoto = Path.Combine(tempDir, "sensitive_cam_" + stamp + ".jpg");
                    string screenPhoto = Path.Combine(tempDir, "sensitive_screen_" + stamp + ".png");

                    File.AppendAllText(logFile, string.Format("[{0}] SENSITIVE ACCESS: {1} ({2})\n", timeStr, windowTitle, reason));

                    CaptureWebcam(camPhoto);
                    CaptureDesktopScreen(screenPhoto);

                    string token = GetTelegramToken();
                    if (!string.IsNullOrEmpty(token))
                    {
                        string captionCam = string.Format("SENSITIVE FILE ACCESS ALERT, Boss! - Trigger: {0} - Target: '{1}' - Time: {2} - Device: Laptop (ELCOT)", reason, windowTitle, timeStr);
                        string captionScreen = string.Format("Screen capture of accessed files: '{0}' at {1} - Say 'ok avan access pannikalam' to authorize, or 'lock' / 'shutdown' to stop them.", windowTitle, timeStr);

                        if (File.Exists(camPhoto) && !IsCameraClosedOrDark(camPhoto) && new FileInfo(camPhoto).Length > 2000)
                        {
                            SendTelegramPhoto(token, defaultChatId, camPhoto, captionCam);
                        }

                        if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                        {
                            SendTelegramPhoto(token, defaultChatId, screenPhoto, captionScreen);
                        }
                    }
                }
                catch (Exception ex)
                {
                    File.AppendAllText(logFile, string.Format("[{0}] Sensitive alert error: {1}\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), ex.Message));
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
                    string timeStr = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss");
                    string stamp = DateTime.Now.ToString("yyyyMMdd_HHmmss");
                    string camPhoto = Path.Combine(tempDir, "intruder_cam_" + stamp + ".jpg");
                    string screenPhoto = Path.Combine(tempDir, "intruder_screen_" + stamp + ".png");

                    File.AppendAllText(logFile, string.Format("[{0}] ALERT TRIGGERED: {1}\n", timeStr, triggerReason));

                    CaptureWebcam(camPhoto);
                    bool dark = IsCameraClosedOrDark(camPhoto);

                    CaptureDesktopScreen(screenPhoto);

                    string token = GetTelegramToken();
                    string captionCam = string.Format("SECURITY ALERT, Boss! - Trigger: {0} - Time: {1} - Device: Laptop (ELCOT)", triggerReason, timeStr);
                    if (dark)
                    {
                        captionCam += " - Notice: Camera shutter is closed or obscured.";
                    }

                    if (!string.IsNullOrEmpty(token))
                    {
                        bool camSent = false;
                        if (File.Exists(camPhoto) && !dark && new FileInfo(camPhoto).Length > 2000)
                        {
                            camSent = SendTelegramPhoto(token, defaultChatId, camPhoto, captionCam);
                        }

                        bool screenSent = false;
                        if (File.Exists(screenPhoto) && new FileInfo(screenPhoto).Length > 1000)
                        {
                            string captionScreen = string.Format("Current screen display at unlock: {0}", timeStr);
                            screenSent = SendTelegramPhoto(token, defaultChatId, screenPhoto, captionScreen);
                        }

                        if (!camSent && !screenSent)
                        {
                            QueueOfflineAlert(triggerReason, timeStr, camPhoto, screenPhoto, captionCam);
                        }
                    }
                    else
                    {
                        QueueOfflineAlert(triggerReason, timeStr, camPhoto, screenPhoto, captionCam);
                    }
                }
                catch (Exception ex)
                {
                    File.AppendAllText(logFile, string.Format("[{0}] Alert dispatch exception: {1}\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), ex.Message));
                }
            });
        }

        // ==================== CAPTURE HELPERS ====================
        private static void CaptureWebcam(string outputPath)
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
                    p.WaitForExit(4000);
                }
            }
            catch (Exception ex)
            {
                File.AppendAllText(logFile, string.Format("[{0}] Webcam error: {1}\n", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), ex.Message));
            }
        }

        private static void CaptureDesktopScreen(string outputPath)
        {
            try
            {
                Thread.Sleep(300);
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
                    string screenCapExe = @"C:\Users\ELCOT\Desktop\JARVIS\backend\voice\ScreenCapture.exe";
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
                File.AppendAllText(logFile, string.Format("[{0}] [OFFLINE VAULT] Stored queued alert locally: {1}\n", time, trigger));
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
                if (string.IsNullOrEmpty(token)) return;

                ProcessStartInfo psiCheck = new ProcessStartInfo
                {
                    FileName = @"C:\Windows\System32\curl.exe",
                    Arguments = "-s -m 3 https://api.telegram.org",
                    UseShellExecute = false,
                    CreateNoWindow = true
                };
                using (Process p = Process.Start(psiCheck))
                {
                    p.WaitForExit(4000);
                    if (p.ExitCode != 0) return;
                }

                File.AppendAllText(logFile, string.Format("[{0}] Internet connection active. Flushing {1} offline alerts to Telegram.\n",
                    DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), files.Length));

                foreach (string f in files)
                {
                    try
                    {
                        string[] lines = File.ReadAllLines(f);
                        string time = "";
                        string cam = "";
                        string screen = "";
                        string caption = "";

                        foreach (string l in lines)
                        {
                            if (l.StartsWith("TIME=")) time = l.Substring(5);
                            else if (l.StartsWith("CAM=")) cam = l.Substring(4);
                            else if (l.StartsWith("SCREEN=")) screen = l.Substring(7);
                            else if (l.StartsWith("CAPTION=")) caption = l.Substring(8);
                        }

                        string syncCaption = string.Format("[OFFLINE SYNC ALERT, Boss!] (Captured while offline at {0}) - {1}", time, caption);

                        if (!string.IsNullOrEmpty(cam) && File.Exists(cam) && !IsCameraClosedOrDark(cam))
                        {
                            SendTelegramPhoto(token, defaultChatId, cam, syncCaption);
                        }

                        if (!string.IsNullOrEmpty(screen) && File.Exists(screen))
                        {
                            string scrCap = string.Format("[OFFLINE SYNC SCREEN] Screen capture taken while offline at {0}", time);
                            SendTelegramPhoto(token, defaultChatId, screen, scrCap);
                        }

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

        private static bool SendTelegramPhoto(string token, string chatId, string photoPath, string caption)
        {
            string curlBin = @"C:\Windows\System32\curl.exe";
            string cleanCaption = caption.Replace("\"", "'").Replace("\r\n", " - ").Replace("\n", " - ");

            for (int attempt = 1; attempt <= 3; attempt++)
            {
                try
                {
                    ProcessStartInfo psi = new ProcessStartInfo
                    {
                        FileName = curlBin,
                        Arguments = string.Format("-s --connect-timeout 6 -X POST \"https://api.telegram.org/bot{0}/sendPhoto\" -F \"chat_id={1}\" -F \"caption={2}\" -F \"photo=@{3}\"", token, chatId, cleanCaption, photoPath),
                        UseShellExecute = false,
                        CreateNoWindow = true
                    };
                    using (Process p = Process.Start(psi))
                    {
                        p.WaitForExit(9000);
                        if (p.ExitCode == 0)
                        {
                            File.AppendAllText(logFile, string.Format("[{0}] Dispatched to Telegram: {1}\n",
                                DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), Path.GetFileName(photoPath)));
                            return true;
                        }
                    }
                }
                catch { }

                Thread.Sleep(2000);
            }
            return false;
        }
    }
}
