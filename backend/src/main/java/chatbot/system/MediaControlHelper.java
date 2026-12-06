package chatbot.system;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Timed media pause/resume helper using pure Play/Pause media key (VK_MEDIA_PLAY_PAUSE = 0xB3)
 * so paused movies/videos can resume cleanly after a requested duration.
 */
public final class MediaControlHelper {

    private static final ScheduledExecutorService SCHED = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "jarvis-media-timer");
        t.setDaemon(true);
        return t;
    });

    private static volatile ScheduledFuture<?> pendingResumeTask = null;
    private static volatile boolean testMode = Boolean.getBoolean("jarvis.test");

    private MediaControlHelper() {}

    public static void setTestMode(boolean enabled) {
        testMode = enabled;
    }

    private static boolean isTestMode() {
        return testMode || Boolean.getBoolean("jarvis.test");
    }

    public static void sendPlayPauseKey() {
        if (isTestMode()) return;
        String ps = "Add-Type -MemberDefinition '[DllImport(\"user32.dll\")] public static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, IntPtr dwExtraInfo);' -Name Win32MediaToggle -Namespace Win32 -ErrorAction SilentlyContinue;\n"
                + "try {\n"
                + "  [Win32.Win32MediaToggle]::keybd_event(0xB3, 0, 1, [IntPtr]::Zero);\n"
                + "  [Win32.Win32MediaToggle]::keybd_event(0xB3, 0, 3, [IntPtr]::Zero);\n"
                + "} catch {}\n";
        ShellRunner.powershellEncoded(ps, Duration.ofSeconds(3));
    }

    /** Pauses currently playing media via Play/Pause key and optionally schedules auto-resume after seconds. */
    public static synchronized String pauseMediaTimed(int resumeAfterSeconds) {
        if (pendingResumeTask != null) {
            pendingResumeTask.cancel(false);
            pendingResumeTask = null;
        }
        sendPlayPauseKey();

        if (resumeAfterSeconds <= 0) {
            return "Paused media playback, Boss.";
        }

        if (!isTestMode()) {
            pendingResumeTask = SCHED.schedule(() -> {
                sendPlayPauseKey();
                System.out.println("[Media] Auto-resumed media after " + resumeAfterSeconds + "s pause.");
            }, resumeAfterSeconds, TimeUnit.SECONDS);
        }

        if (resumeAfterSeconds >= 60 && resumeAfterSeconds % 60 == 0) {
            int mins = resumeAfterSeconds / 60;
            return "Paused playback for " + mins + " minute(s), Boss. I will resume it automatically.";
        }
        return "Paused playback for " + resumeAfterSeconds + " second(s), Boss. I will resume it automatically.";
    }
}
