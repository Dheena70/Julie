package chatbot.system;

import chatbot.ReminderManager;
import chatbot.SystemController;
import java.io.File;
import java.nio.file.Files;

public class RealSystemActions implements SystemActions {

    @Override
    public String shutdown(int seconds) {
        return SystemController.shutdown(seconds);
    }

    @Override
    public String abortShutdown() {
        return SystemController.abortShutdown();
    }

    @Override
    public String restart(int seconds) {
        return SystemController.restart(seconds);
    }

    @Override
    public String lockWorkstation() {
        return SystemController.lockWorkstation();
    }

    @Override
    public String handleUnlockRequest(String pin) {
        return SystemController.handleUnlockRequest(pin);
    }

    @Override
    public String sleepSystem() {
        return SystemController.sleepSystem();
    }

    @Override
    public String turnOffScreen() {
        return SystemController.turnOffScreen();
    }

    @Override
    public String wakeScreen() {
        return SystemController.wakeScreen();
    }

    @Override
    public String toggleDarkMode(String state) {
        return SystemController.toggleDarkMode(state);
    }

    @Override
    public String toggleRadio(String radio, String state) {
        return SystemController.toggleRadio(radio, state);
    }

    @Override
    public String changeVolume(String level) {
        return SystemController.changeVolume(level);
    }

    @Override
    public String pauseMedia() {
        return SystemController.pauseMedia();
    }

    @Override
    public boolean stopSpeaking() {
        return SystemController.stopSpeaking();
    }

    @Override
    public String speak(String text) {
        SystemController.speak(text);
        return "spoken";
    }

    @Override
    public String launchApp(String appName) {
        return SystemController.launchApp(appName);
    }

    @Override
    public String closeApp(String appName) {
        return SystemController.closeApp(appName);
    }

    @Override
    public String closeAllApps() {
        return SystemController.closeAllApps();
    }

    @Override
    public String openFolder(String folderName) {
        return SystemController.openFolder(folderName);
    }

    @Override
    public String openUrl(String url) {
        return SystemController.openUrl(url);
    }

    @Override
    public String searchGoogle(String query) {
        return SystemController.searchGoogle(query);
    }

    @Override
    public String searchYouTube(String query) {
        return SystemController.searchYouTube(query);
    }

    @Override
    public String playYouTube(String query) {
        return SystemController.playYouTube(query);
    }

    @Override
    public String playSpotify(String query) {
        return SystemController.playSpotify(query);
    }

    @Override
    public String captureScreenshot(String target) {
        return SystemController.captureScreenshot(target);
    }

    @Override
    public boolean isScreenRecording() {
        try {
            File statusFile = new File("C:\\Users\\ELCOT\\Desktop\\JARVIS\\backend\\temp", "recording_status.txt");
            if (statusFile.exists()) {
                String curStatus = Files.readString(statusFile.toPath()).trim();
                return curStatus.startsWith("RECORDING:");
            }
        } catch (Exception e) {}
        return false;
    }

    @Override
    public String startScreenRecording() {
        return SystemController.startScreenRecording();
    }

    @Override
    public String stopScreenRecording() {
        return SystemController.stopScreenRecording();
    }

    @Override
    public String simulateHotkey(String combo) {
        return SystemController.simulateHotkey(combo);
    }

    @Override
    public String setTimer(int seconds, String reason) {
        return SystemController.setTimer(seconds, reason);
    }

    @Override
    public String cancelTimer() {
        int count = TimerRegistry.getInstance().cancelAll();
        if (count > 0) {
            return "Active timer cancelled, Boss.";
        }
        return "No active timer, Boss.";
    }

    @Override
    public String setAlarm(String timeStr, String label) {
        return SystemController.setAlarm(timeStr, label);
    }

    @Override
    public String cancelAlarm() {
        return "Alarm cancelled, Boss.";
    }

    @Override
    public String cancelReminder() {
        return ReminderManager.getInstance().cancelRemindersSmart(false);
    }

    @Override
    public String sendWhatsApp(String target, String message) {
        return SystemController.sendWhatsApp(target, message);
    }

    @Override
    public String getBatteryStatus() {
        return SystemController.getBatteryStatus();
    }

    @Override
    public String getDiskStatus() {
        return SystemController.getDiskStatus();
    }

    @Override
    public String getSystemInfo() {
        return SystemController.getSystemInfo();
    }

    @Override
    public String checkSystemUsageStatus() {
        return SystemController.checkSystemUsageStatus();
    }

    @Override
    public String getActiveWindowTitle() {
        return SystemController.getActiveWindowTitle();
    }

    @Override
    public String getOpenAppsSummary() {
        return SystemController.getOpenAppsSummary();
    }

    @Override
    public String getClipboardText() {
        return SystemController.getClipboardText();
    }

    @Override
    public String analyzeClipboard() {
        return SystemController.analyzeClipboard();
    }

    @Override
    public String getCurrentContextSummary() {
        return SystemController.getCurrentContextSummary();
    }

    @Override
    public String authorizeAccess() {
        return SystemController.authorizeAccess();
    }

    @Override
    public String resumeSurveillance() {
        return SystemController.resumeSurveillance();
    }

    @Override
    public String generateImage(String prompt) {
        return SystemController.generateImage(prompt);
    }

    @Override
    public String executeVideoEdit(String prompt) {
        return SystemController.executeVideoEdit(prompt);
    }

    @Override
    public boolean isScreenLocked() {
        try {
            ShellRunner.Result r = ShellRunner.exec(java.util.List.of("tasklist.exe", "/FI", "IMAGENAME eq LogonUI.exe"), java.time.Duration.ofSeconds(3));
            return r != null && r.output() != null && r.output().contains("LogonUI.exe");
        } catch (Exception e) {
            return false;
        }
    }
}
