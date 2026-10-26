package chatbot.system;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PinLockoutTracker {

    private static final File DEFAULT_STATE_FILE = new File("data/private/pin_lock.json");
    private static final PinLockoutTracker INSTANCE = new PinLockoutTracker(DEFAULT_STATE_FILE, Clock.systemDefaultZone());
    public static PinLockoutTracker getInstance() { return INSTANCE; }

    private File stateFile;
    private Clock clock;
    private int failureCount = 0;
    private long lockoutUntilMs = 0L;
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MS = 5 * 60 * 1000L; // 5 minutes

    public PinLockoutTracker(File stateFile, Clock clock) {
        this.stateFile = stateFile != null ? stateFile : DEFAULT_STATE_FILE;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
        load();
    }

    public synchronized void setStateFile(File file) {
        this.stateFile = file != null ? file : DEFAULT_STATE_FILE;
        load();
    }

    public synchronized void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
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

    public synchronized long getRemainingLockoutMinutes() {
        long sec = getRemainingLockoutSeconds();
        if (sec <= 0) return 0L;
        return (sec + 59L) / 60L;
    }

    public synchronized int getFailureCount() {
        return failureCount;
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
        failureCount = 0;
        lockoutUntilMs = 0L;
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
