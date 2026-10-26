package chatbot.system;

public interface SystemActions {
    String shutdown(int seconds);
    String abortShutdown();
    String restart(int seconds);
    String lockWorkstation();
    String handleUnlockRequest(String pin);
    String sleepSystem();
    String turnOffScreen();
    String wakeScreen();
    String toggleDarkMode(String state);
    String toggleRadio(String radio, String state);
    String changeVolume(String level);
    String pauseMedia();
    boolean stopSpeaking();
    String launchApp(String appName);
    String closeApp(String appName);
    String closeAllApps();
    String openFolder(String folderName);
    String openUrl(String url);
    String searchGoogle(String query);
    String searchYouTube(String query);
    String playYouTube(String query);
    String playSpotify(String query);
    String captureScreenshot(String target);
    boolean isScreenRecording();
    String startScreenRecording();
    String stopScreenRecording();
    String simulateHotkey(String combo);
    String setTimer(int seconds, String reason);
    String cancelTimer();
    String setAlarm(String timeStr, String label);
    String cancelAlarm();
    String cancelReminder();
    String sendWhatsApp(String target, String message);
    String getBatteryStatus();
    String getDiskStatus();
    String getSystemInfo();
    String checkSystemUsageStatus();
    String getActiveWindowTitle();
    String getOpenAppsSummary();
    String getClipboardText();
    String analyzeClipboard();
    String getCurrentContextSummary();
    String authorizeAccess();
    String resumeSurveillance();
    String generateImage(String prompt);
    String executeVideoEdit(String prompt);
    default boolean isScreenLocked() { return false; }
    default String speak(String text) { return ""; }
}
