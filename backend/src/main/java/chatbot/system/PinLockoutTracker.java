package chatbot.system;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PinLockoutTracker {

    private final File stateFile;
    private final Clock clock;
    private int failureCount = 0;
    private long lockoutUntilMs = 0L;
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MS = 5 * 60 * 1000L; // 5 minutes

    public PinLockoutTracker(File stateFile, Clock clock) {
        this.stateFile = stateFile;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        load();
    }

    public synchronized boolean isLocked() {
        long now = clock.millis();
        if (lockoutUntilMs > now) {
            return true;
        }
        if (lockoutUntilMs > 0 && lockoutUntilMs <= now) {
            // Lockout expired
            lockoutUntilMs = 0L;
            failureCount = 0;
            save();
        }
        return false;
    }

    public synchronized long getRemainingLockoutSeconds() {
        long now = clock.millis();
        if (lockoutUntilMs > now) {
            return (lockoutUntilMs - now + 999L) / 1000L;
        }
        return 0L;
    }

    public synchronized void recordFailure() {
        failureCount++;
        if (failureCount >= MAX_ATTEMPTS) {
            lockoutUntilMs = clock.millis() + LOCKOUT_DURATION_MS;
        }
        save();
    }

    public synchronized void recordSuccess() {
        failureCount = 0;
        lockoutUntilMs = 0L;
        save();
    }

    public synchronized void reset() {
        failureCount = 0;
        lockoutUntilMs = 0L;
        save();
    }

    private void load() {
        if (stateFile == null || !stateFile.exists()) return;
        try {
            String content = Files.readString(stateFile.toPath(), StandardCharsets.UTF_8);
            Pattern pFail = Pattern.compile("\"failureCount\"\\s*:\\s*(\\d+)");
            Pattern pLock = Pattern.compile("\"lockoutUntilMs\"\\s*:\\s*(\\d+)");
            Matcher mFail = pFail.matcher(content);
            Matcher mLock = pLock.matcher(content);
            if (mFail.find()) failureCount = Integer.parseInt(mFail.group(1));
            if (mLock.find()) lockoutUntilMs = Long.parseLong(mLock.group(1));
        } catch (Exception e) {
            System.err.println("Failed to read pin_lock.json: " + e.getMessage());
        }
    }

    private void save() {
        if (stateFile == null) return;
        try {
            File parent = stateFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            String json = "{\n  \"failureCount\": " + failureCount + ",\n  \"lockoutUntilMs\": " + lockoutUntilMs + "\n}\n";
            Files.writeString(stateFile.toPath(), json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Failed to save pin_lock.json: " + e.getMessage());
        }
    }
}
