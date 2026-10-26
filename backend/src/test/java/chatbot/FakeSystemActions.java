package chatbot;

import chatbot.system.SystemActions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class FakeSystemActions implements SystemActions {

    public final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    public volatile String activeWindowTitle = "Code - Visual Studio Code";
    public volatile boolean recording = false;
    public volatile boolean screenLocked = false;

    @Override
    public boolean isScreenLocked() {
        return screenLocked;
    }

    private void record(String call) {
        calls.add(call);
    }

    public boolean hasCalled(String prefix) {
        synchronized (calls) {
            return calls.stream().anyMatch(c -> c.startsWith(prefix));
        }
    }

    @Override
    public String shutdown(int seconds) {
        record("shutdown:" + seconds);
        return "Initiating system shutdown in " + seconds + " seconds, Boss. Say 'cancel shutdown' if you wish to abort.";
    }

    @Override
    public String abortShutdown() {
        record("abortShutdown");
        return "Shutdown canceled, Sir.";
    }

    @Override
    public String restart(int seconds) {
        record("restart:" + seconds);
        return "Restarting system now, Boss. System will reboot in " + seconds + " seconds. Say 'cancel shutdown' if you wish to abort.";
    }

    @Override
    public String lockWorkstation() {
        record("lockWorkstation");
        return "Locking workstation, Sir.";
    }

    @Override
    public String handleUnlockRequest(String pin) {
        record("handleUnlockRequest:" + pin);
        return "Unlock requested, Sir.";
    }

    @Override
    public String sleepSystem() {
        record("sleepSystem");
        return "Putting system to sleep, Sir.";
    }

    @Override
    public String turnOffScreen() {
        record("turnOffScreen");
        return "Display turned off, Sir.";
    }

    @Override
    public String wakeScreen() {
        record("wakeScreen");
        return "Screen display has been awakened and turned ON, Boss.";
    }

    @Override
    public String toggleDarkMode(String state) {
        record("toggleDarkMode:" + state);
        return "Dark mode toggled to " + state + ", Sir.";
    }

    @Override
    public String toggleRadio(String radio, String state) {
        record("toggleRadio:" + radio + ":" + state);
        return radio + " toggled to " + state + ", Sir.";
    }

    @Override
    public String changeVolume(String level) {
        record("changeVolume:" + level);
        return "Volume adjusted: " + level + ", Sir.";
    }

    @Override
    public String pauseMedia() {
        record("pauseMedia");
        return "Media playback paused, Sir.";
    }

    @Override
    public boolean stopSpeaking() {
        record("stopSpeaking");
        return true;
    }

    public volatile String lastSpoken = "";

    @Override
    public String speak(String text) {
        this.lastSpoken = text;
        return "spoken";
    }

    @Override
    public String launchApp(String appName) {
        record("launchApp:" + appName);
        return "Launching " + appName + ", Sir.";
    }

    @Override
    public String closeApp(String appName) {
        record("closeApp:" + appName);
        return "Closed " + appName + ", Boss.";
    }

    @Override
    public String closeAllApps() {
        record("closeAllApps");
        return "Closed running applications, Boss.";
    }

    @Override
    public String openFolder(String folderName) {
        record("openFolder:" + folderName);
        return "Opening " + folderName + " folder for you.";
    }

    @Override
    public String openUrl(String url) {
        record("openUrl:" + url);
        return "Opening link in your browser.";
    }

    @Override
    public String searchGoogle(String query) {
        record("searchGoogle:" + query);
        return "Searching Google for: " + query;
    }

    @Override
    public String searchYouTube(String query) {
        record("searchYouTube:" + query);
        return "Searching YouTube for: " + query;
    }

    @Override
    public String playYouTube(String query) {
        record("playYouTube:" + query);
        return "Playing " + query + " on YouTube, Sir.";
    }

    @Override
    public String playSpotify(String query) {
        record("playSpotify:" + query);
        return "Playing " + query + " on Spotify, Sir.";
    }

    @Override
    public String captureScreenshot(String target) {
        record("captureScreenshot:" + target);
        return "Screenshot captured, Sir.";
    }

    @Override
    public boolean isScreenRecording() {
        return recording;
    }

    @Override
    public String startScreenRecording() {
        record("startScreenRecording");
        recording = true;
        return "Screen recording started, Boss.";
    }

    @Override
    public String stopScreenRecording() {
        record("stopScreenRecording");
        recording = false;
        return "Screen recording stopped, Boss.";
    }

    @Override
    public String simulateHotkey(String combo) {
        record("simulateHotkey:" + combo);
        return "Hotkey simulated: " + combo;
    }

    @Override
    public String setTimer(int seconds, String reason) {
        record("setTimer:" + seconds + ":" + reason);
        return "Timer set for " + seconds + " seconds (" + reason + "), Sir.";
    }

    @Override
    public String cancelTimer() {
        record("cancelTimer");
        return "Timer cancelled, Boss.";
    }

    @Override
    public String setAlarm(String timeStr, String label) {
        record("setAlarm:" + timeStr + ":" + label);
        return "Alarm set for " + timeStr + " (" + label + "), Sir.";
    }

    @Override
    public String cancelAlarm() {
        record("cancelAlarm");
        return "Alarm cancelled, Boss.";
    }

    @Override
    public String cancelReminder() {
        record("cancelReminder");
        return "Reminder cancelled, Boss.";
    }

    @Override
    public String sendWhatsApp(String target, String message) {
        record("sendWhatsApp:" + target + ":" + message);
        return "WhatsApp message sent to " + target + ", Sir.";
    }

    @Override
    public String getBatteryStatus() {
        record("getBatteryStatus");
        return "Battery is at 85% and charging, Boss.";
    }

    @Override
    public String getDiskStatus() {
        record("getDiskStatus");
        return "Drive C: has 120 GB free out of 500 GB.";
    }

    @Override
    public String getSystemInfo() {
        record("getSystemInfo");
        return "System CPU Cores: 8 cores. JVM Memory: 50 MB used / 512 MB max allocated.";
    }

    @Override
    public String checkSystemUsageStatus() {
        record("checkSystemUsageStatus");
        return "System usage is nominal, Boss.";
    }

    @Override
    public String getActiveWindowTitle() {
        record("getActiveWindowTitle");
        return activeWindowTitle;
    }

    @Override
    public String getOpenAppsSummary() {
        record("getOpenAppsSummary");
        return "- Chrome\n- VS Code";
    }

    public volatile String clipboardText = "sample clipboard content";

    @Override
    public String getClipboardText() {
        record("getClipboardText");
        return clipboardText;
    }

    @Override
    public String analyzeClipboard() {
        record("analyzeClipboard");
        return "Clipboard contains sample text.";
    }

    @Override
    public String getCurrentContextSummary() {
        record("getCurrentContextSummary");
        return "Active application: VS Code";
    }

    @Override
    public String authorizeAccess() {
        record("authorizeAccess");
        return "Access authorized, Sir.";
    }

    @Override
    public String resumeSurveillance() {
        record("resumeSurveillance");
        return "Surveillance active, Boss.";
    }

    @Override
    public String generateImage(String prompt) {
        record("generateImage:" + prompt);
        return "Image generation initiated for: " + prompt;
    }

    @Override
    public String executeVideoEdit(String prompt) {
        record("executeVideoEdit:" + prompt);
        return "Video editing initiated for: " + prompt;
    }
}
