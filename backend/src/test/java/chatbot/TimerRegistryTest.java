package chatbot;

import chatbot.system.TimerRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class TimerRegistryTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void assertTrue(String desc, boolean cond) {
        if (cond) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc);
            failed++;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("Running TimerRegistry Tests...");

        TimerRegistry reg = TimerRegistry.getInstance();
        reg.reset();

        // 1. Initial state
        assertTrue("Initially no active timer", !reg.hasActiveTimer());
        assertTrue("Initial count is 0", reg.getActiveTimerCount() == 0);

        // 2. Schedule timer
        AtomicBoolean fired = new AtomicBoolean(false);
        String id1 = reg.schedule(300, "tea", () -> fired.set(true));
        assertTrue("Schedule returns non-null timer ID", id1 != null && !id1.isEmpty());
        assertTrue("Has active timer after schedule", reg.hasActiveTimer());
        assertTrue("Active timer count is 1", reg.getActiveTimerCount() == 1);

        // 3. Cancel active timer
        boolean cancelled = reg.cancel(id1);
        assertTrue("Cancel returns true for active timer", cancelled);
        assertTrue("Has active timer is false after cancel", !reg.hasActiveTimer());
        assertTrue("Active timer count is 0 after cancel", reg.getActiveTimerCount() == 0);
        assertTrue("Callback was not fired after cancellation", !fired.get());

        // 4. Cancel non-existent timer
        boolean cancelBogus = reg.cancel("non_existent_id");
        assertTrue("Cancel returns false for bogus timer", !cancelBogus);

        // 5. Multiple timers and cancelAll
        reg.schedule(100, "timer1", () -> {});
        reg.schedule(200, "timer2", () -> {});
        assertTrue("Active count is 2", reg.getActiveTimerCount() == 2);
        int cancelledCount = reg.cancelAll();
        assertTrue("cancelAll cancels all 2 timers", cancelledCount == 2);
        assertTrue("Active count is 0 after cancelAll", reg.getActiveTimerCount() == 0);

        // 6. Thread-safety: concurrent schedules and cancellations
        AtomicInteger successSchedules = new AtomicInteger(0);
        AtomicInteger successCancels = new AtomicInteger(0);
        Thread[] threads = new Thread[10];
        for (int i = 0; i < 10; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> {
                String tid = reg.schedule(60 + idx, "thread_" + idx, () -> {});
                if (tid != null) {
                    successSchedules.incrementAndGet();
                    if (reg.cancel(tid)) {
                        successCancels.incrementAndGet();
                    }
                }
            });
            threads[i].start();
        }
        for (Thread t : threads) {
            t.join();
        }

        assertTrue("Concurrent schedules succeeded: " + successSchedules.get(), successSchedules.get() == 10);
        assertTrue("Concurrent cancels succeeded: " + successCancels.get(), successCancels.get() == 10);
        assertTrue("Clean state after concurrency", reg.getActiveTimerCount() == 0);

        // 7. Race condition test: concurrent fire vs cancel
        AtomicInteger raceFires = new AtomicInteger(0);
        AtomicInteger raceCancels = new AtomicInteger(0);
        for (int i = 0; i < 20; i++) {
            final int idx = i;
            String tid = reg.schedule(1, "race_" + idx, () -> raceFires.incrementAndGet());
            Thread cancelThread = new Thread(() -> {
                if (reg.cancel(tid)) {
                    raceCancels.incrementAndGet();
                }
            });
            cancelThread.start();
            cancelThread.join();
        }
        Thread.sleep(1100); // wait past the 1s delay
        assertTrue("Race condition consistency: fires + cancels == 20 (" + raceFires.get() + " fires, " + raceCancels.get() + " cancels)",
                raceFires.get() + raceCancels.get() == 20);

        reg.reset();

        System.out.println("\nTimerRegistry Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
