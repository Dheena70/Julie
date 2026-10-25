package chatbot.system;

import java.util.Optional;

public class TimerRegistry {

    private static final TimerRegistry INSTANCE = new TimerRegistry();

    public static TimerRegistry getInstance() {
        return INSTANCE;
    }

    public synchronized String schedule(int seconds, String label, Runnable onComplete) {
        return null; // SKELETON: will fail tests
    }

    public synchronized boolean cancel(String timerId) {
        return false; // SKELETON: will fail tests
    }

    public synchronized int cancelAll() {
        return 0; // SKELETON: will fail tests
    }

    public synchronized boolean hasActiveTimer() {
        return false; // SKELETON: will fail tests
    }

    public synchronized int getActiveTimerCount() {
        return 0; // SKELETON: will fail tests
    }

    public synchronized void reset() {
    }
}
