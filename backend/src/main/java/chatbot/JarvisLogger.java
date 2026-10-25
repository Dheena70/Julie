package chatbot;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Simple structured logger with daily rotating file.
 */
public class JarvisLogger {

    private static final String LOG_DIR = "logs";
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final ReentrantLock lock = new ReentrantLock();

    static {
        new java.io.File(LOG_DIR).mkdirs();
    }

    public static void info(String message) {
        log("INFO", message);
    }

    public static void warn(String message) {
        log("WARN", message);
    }

    public static void error(String message) {
        log("ERROR", message);
    }

    public static void error(String message, Throwable t) {
        log("ERROR", message + " | " + t.getClass().getSimpleName() + ": " + t.getMessage());
        if (t.getStackTrace().length > 0) {
            log("ERROR", "  at " + t.getStackTrace()[0].toString());
        }
    }

    private static void log(String level, String message) {
        String timestamp = LocalDateTime.now().format(TIME_FMT);
        String line = timestamp + " [" + level + "] " + message;

        // Console
        if ("ERROR".equals(level) || "WARN".equals(level)) {
            System.err.println(line);
        } else {
            System.out.println(line);
        }

        // File (daily rotating)
        lock.lock();
        try {
            String fileName = LOG_DIR + "/jarvis-" + LocalDateTime.now().format(DATE_FMT) + ".log";
            try (PrintWriter out = new PrintWriter(new FileWriter(fileName, true))) {
                out.println(line);
            }
        } catch (IOException e) {
            System.err.println("Failed to write log: " + e.getMessage());
        } finally {
            lock.unlock();
        }
    }
}
