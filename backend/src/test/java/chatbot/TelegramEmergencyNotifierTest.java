package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class TelegramEmergencyNotifierTest {

    private static final String TEST_TOKEN = "123456789:AAFlkjhsdf89234jklnsdf_SECRETTOKEN";
    private static final String TEST_CHAT_ID = "-1001234567890";

    public static void main(String[] args) throws Exception {
        System.out.println("Running TelegramEmergencyNotifierTest...");
        int passed = 0;
        int failed = 0;

        // Test 1: HTTP 200 ok:true delivery
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            List<String> receivedBodies = new ArrayList<>();
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                InputStream is = exchange.getRequestBody();
                String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                receivedBodies.add(body);
                byte[] response = "{\"ok\":true,\"result\":{\"message_id\":42}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(50);

            notifier.notify(null, "Test Emergency Alert");
            server.stop(0);

            if (receivedBodies.size() == 1
                    && receivedBodies.get(0).contains(TEST_CHAT_ID)
                    && receivedBodies.get(0).contains("Test Emergency Alert")) {
                System.out.println("PASS: test200OkTrue delivered successfully");
                passed++;
            } else {
                System.err.println("FAIL: test200OkTrue body mismatch: " + receivedBodies);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: test200OkTrue threw exception: " + e.getMessage());
            failed++;
        }

        // Test 2: HTTP 200 ok:false failure
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                byte[] response = "{\"ok\":false,\"description\":\"Bad Request: chat not found\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(20);

            boolean threw = false;
            try {
                notifier.notify(null, "Test Alert");
            } catch (Exception ex) {
                threw = true;
            }
            server.stop(0);

            if (threw) {
                System.out.println("PASS: test200OkFalse threw on ok:false");
                passed++;
            } else {
                System.err.println("FAIL: test200OkFalse did not throw on ok:false");
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: test200OkFalse unexpected setup error: " + e.getMessage());
            failed++;
        }

        // Test 3: HTTP 500 with retry success
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AtomicInteger attempts = new AtomicInteger(0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                int att = attempts.incrementAndGet();
                if (att == 1) {
                    byte[] response = "Internal Server Error".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(500, response.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(response);
                    }
                } else {
                    byte[] response = "{\"ok\":true,\"result\":{\"message_id\":43}}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, response.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(response);
                    }
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(50);

            notifier.notify(null, "Test Alert with Retry");
            server.stop(0);

            if (attempts.get() == 2) {
                System.out.println("PASS: test500RetrySuccess recovered on attempt 2");
                passed++;
            } else {
                System.err.println("FAIL: test500RetrySuccess expected 2 attempts, got " + attempts.get());
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: test500RetrySuccess threw unexpected error: " + e.getMessage());
            failed++;
        }

        // Test 4: HTTP 500 failure after retry
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AtomicInteger attempts = new AtomicInteger(0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                attempts.incrementAndGet();
                byte[] response = "Internal Server Error".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(20);

            boolean threw = false;
            try {
                notifier.notify(null, "Test Alert Failing");
            } catch (Exception ex) {
                threw = true;
            }
            server.stop(0);

            if (threw && attempts.get() == 2) {
                System.out.println("PASS: test500RetryFailure threw after exhausting retry budget");
                passed++;
            } else {
                System.err.println("FAIL: test500RetryFailure expected throw after 2 attempts, threw=" + threw + ", att=" + attempts.get());
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: test500RetryFailure setup error: " + e.getMessage());
            failed++;
        }

        // Test 5: Missing token check
        try {
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier("", TEST_CHAT_ID);
            boolean threw = false;
            try {
                notifier.notify(null, "Test");
            } catch (IllegalStateException e) {
                threw = true;
            }
            if (threw && !notifier.isConfigured()) {
                System.out.println("PASS: testMissingToken rejected unconfigured token");
                passed++;
            } else {
                System.err.println("FAIL: testMissingToken did not reject empty token");
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testMissingToken error: " + e.getMessage());
            failed++;
        }

        // Test 6: Invalid Chat ID check (must be negative group ID)
        try {
            TelegramEmergencyNotifier notifierPositive = new TelegramEmergencyNotifier(TEST_TOKEN, "987654321");
            TelegramEmergencyNotifier notifierNonNumeric = new TelegramEmergencyNotifier(TEST_TOKEN, "invalid_id");
            boolean threwPositive = false;
            boolean threwNonNumeric = false;
            try {
                notifierPositive.notify(null, "Test");
            } catch (IllegalArgumentException e) {
                threwPositive = true;
            }
            try {
                notifierNonNumeric.notify(null, "Test");
            } catch (IllegalArgumentException e) {
                threwNonNumeric = true;
            }

            if (threwPositive && threwNonNumeric && !notifierPositive.isConfigured() && !notifierNonNumeric.isConfigured()) {
                System.out.println("PASS: testInvalidChatId validated negative group ID requirement");
                passed++;
            } else {
                System.err.println("FAIL: testInvalidChatId failed: threwPositive=" + threwPositive + ", threwNonNumeric=" + threwNonNumeric);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testInvalidChatId error: " + e.getMessage());
            failed++;
        }

        // Test 7: Timeout budget <= 8s with hanging fake server
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                try {
                    Thread.sleep(10000); // Hang beyond timeout budget
                } catch (InterruptedException ignored) {}
                exchange.sendResponseHeaders(200, 0);
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            // Inject small timeouts: 1s connect, 1s per-attempt, 2s overall budget, 50ms retry
            notifier.setTimeouts(1, 1, 2, 50);

            long start = System.nanoTime();
            boolean threw = false;
            try {
                notifier.notify(null, "Test Hanging Alert");
            } catch (Exception e) {
                threw = true;
            }
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            server.stop(0);

            // Overall budget was 2s, elapsed must be strictly less than 2500ms (budget + margin)
            if (threw && elapsedMs < 2500) {
                System.out.println("PASS: testOverallTimeoutBudgetHangingServer completed in " + elapsedMs + "ms (< 2500ms budget+margin)");
                passed++;
            } else {
                System.err.println("FAIL: testOverallTimeoutBudgetHangingServer threw=" + threw + ", elapsedMs=" + elapsedMs);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testOverallTimeoutBudgetHangingServer error: " + e.getMessage());
            failed++;
        }

        // Test 8: Concurrent dispatch: Telegram starts first, WhatsApp runs concurrently without blocking
        try {
            Path tempFixture = Files.createTempFile("emg_dual_fixture_", ".json");
            String fixtureJson = "{\n"
                    + "  \"contacts\": [\n"
                    + "    {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contactAlias\": \"dad\"},\n"
                    + "    {\"relation\": \"Brother\", \"name\": \"Dinesh\", \"phone\": \"919000000002\", \"contactAlias\": \"dinesh\"}\n"
                    + "  ]\n"
                    + "}\n";
            Files.writeString(tempFixture, fixtureJson, StandardCharsets.UTF_8);

            ContactBook.useFixture(tempFixture);
            EmergencyManager.reset();
            EmergencyManager.useFixture(tempFixture);
            EmergencyManager.setAsyncDispatch(false);

            List<String> dispatchStartOrder = Collections.synchronizedList(new ArrayList<>());
            AtomicLong tgStartTime = new AtomicLong(0);
            AtomicLong waStartTime = new AtomicLong(0);

            java.util.concurrent.atomic.AtomicReference<String> tgMsgRef = new java.util.concurrent.atomic.AtomicReference<>(null);
            EmergencyManager.setTelegramNotifier((target, msg) -> {
                dispatchStartOrder.add("telegram");
                tgStartTime.set(System.currentTimeMillis());
                tgMsgRef.set(msg);
                Thread.sleep(800); // Simulate slow Telegram dispatch
            });
            EmergencyManager.setNotifier((target, msg) -> {
                if (waStartTime.get() == 0) {
                    waStartTime.set(System.currentTimeMillis());
                }
                dispatchStartOrder.add("whatsapp:" + target);
            });

            long broadcastStart = System.currentTimeMillis();
            String broadcastResult = EmergencyManager.broadcastEmergency("Test SOS Dual Channel Concurrent");

            Files.deleteIfExists(tempFixture);
            EmergencyManager.resetNotifier();

            boolean orderOk = !dispatchStartOrder.isEmpty() && dispatchStartOrder.get(0).equals("telegram");
            // WhatsApp started concurrently without waiting for Telegram's 800ms sleep to finish
            long delayToWa = waStartTime.get() - tgStartTime.get();
            boolean concurrentOk = delayToWa < 400; // started almost simultaneously

            boolean replyMentionsTelegram = broadcastResult.contains("Telegram Emergency Channel: DELIVERED");
            boolean replyMentions112 = broadcastResult.contains("112");
            boolean tgFamilyMsgOk = tgMsgRef.get() != null
                    && tgMsgRef.get().contains("112")
                    && tgMsgRef.get().contains("Time:")
                    && !tgMsgRef.get().contains("maps.google.com");

            if (orderOk && concurrentOk && replyMentionsTelegram && replyMentions112 && tgFamilyMsgOk) {
                System.out.println("PASS: testConcurrentDispatch Telegram started first, WhatsApp ran concurrently (delay=" + delayToWa + "ms), familyMsg verified");
                passed++;
            } else {
                System.err.println("FAIL: testConcurrentDispatch orderOk=" + orderOk + ", concurrentOk=" + concurrentOk + ", familyMsgOk=" + tgFamilyMsgOk + ", reply=" + broadcastResult);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testConcurrentDispatch error: " + e.getMessage());
            failed++;
        }

        // Test 9: Telegram failure does not block WhatsApp dispatch
        try {
            Path tempFixture = Files.createTempFile("emg_tg_fail_fixture_", ".json");
            String fixtureJson = "{\n"
                    + "  \"contacts\": [\n"
                    + "    {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contactAlias\": \"dad\"}\n"
                    + "  ]\n"
                    + "}\n";
            Files.writeString(tempFixture, fixtureJson, StandardCharsets.UTF_8);

            ContactBook.useFixture(tempFixture);
            EmergencyManager.reset();
            EmergencyManager.useFixture(tempFixture);
            EmergencyManager.setAsyncDispatch(false);

            List<String> whatsAppCalls = Collections.synchronizedList(new ArrayList<>());
            EmergencyManager.setTelegramNotifier((target, msg) -> {
                throw new IOException("Simulated Telegram outage");
            });
            EmergencyManager.setNotifier((target, msg) -> {
                whatsAppCalls.add(target);
            });

            String broadcastResult = EmergencyManager.broadcastEmergency("Test TG Fail");

            Files.deleteIfExists(tempFixture);
            EmergencyManager.resetNotifier();

            boolean reportFailedTg = broadcastResult.contains("Telegram Emergency Channel: FAILED");
            boolean whatsappDelivered = whatsAppCalls.contains("919000000001");

            if (reportFailedTg && whatsappDelivered) {
                System.out.println("PASS: testTelegramFailWhatsAppContinues preserved WhatsApp redundancy");
                passed++;
            } else {
                System.err.println("FAIL: testTelegramFailWhatsAppContinues failedTg=" + reportFailedTg + ", wa=" + whatsappDelivered);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testTelegramFailWhatsAppContinues error: " + e.getMessage());
            failed++;
        }

        // Test 10: Supergroup migration detection (HTTP 400 migrate_to_chat_id)
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                byte[] response = "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: group chat was upgraded to a supergroup chat\",\"parameters\":{\"migrate_to_chat_id\":-100987654321}}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(400, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(20);

            String caughtMsg = null;
            try {
                notifier.notify(null, "Test Migration");
            } catch (Exception ex) {
                caughtMsg = ex.getMessage();
            }
            server.stop(0);

            if (caughtMsg != null && caughtMsg.contains("migrated to supergroup -100987654321") && caughtMsg.contains("update emergency_chat.txt")) {
                System.out.println("PASS: test400SupergroupMigration detected migration and prompted update");
                passed++;
            } else {
                System.err.println("FAIL: test400SupergroupMigration unexpected message: " + caughtMsg);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: test400SupergroupMigration error: " + e.getMessage());
            failed++;
        }

        // Test 11: Comprehensive Token Leak Scan across ALL sinks and ALL 4 failure modes
        try {
            String secretToken = "SECRET_TOKEN_VALUE_NEVER_LEAK_12345";
            String[] failureModes = {"500_server_error", "timeout", "400_migration", "malformed_json"};
            boolean allModesClean = true;

            for (String mode : failureModes) {
                HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                List<String> requestBodies = new ArrayList<>();
                List<String> requestHeadersList = new ArrayList<>();
                server.createContext("/bot" + secretToken + "/sendMessage", exchange -> {
                    try {
                        InputStream is = exchange.getRequestBody();
                        requestBodies.add(new String(is.readAllBytes(), StandardCharsets.UTF_8));
                        requestHeadersList.add(exchange.getRequestHeaders().toString());

                        if (mode.equals("500_server_error")) {
                            byte[] resp = "500 Internal Error".getBytes(StandardCharsets.UTF_8);
                            exchange.sendResponseHeaders(500, resp.length);
                            exchange.getResponseBody().write(resp);
                        } else if (mode.equals("timeout")) {
                            Thread.sleep(3000);
                            exchange.sendResponseHeaders(200, 0);
                        } else if (mode.equals("400_migration")) {
                            byte[] resp = "{\"ok\":false,\"description\":\"migrated\",\"parameters\":{\"migrate_to_chat_id\":-100555}}".getBytes(StandardCharsets.UTF_8);
                            exchange.sendResponseHeaders(400, resp.length);
                            exchange.getResponseBody().write(resp);
                        } else {
                            byte[] resp = "{malformed json!!}".getBytes(StandardCharsets.UTF_8);
                            exchange.sendResponseHeaders(200, resp.length);
                            exchange.getResponseBody().write(resp);
                        }
                    } catch (Exception ignored) {} finally {
                        exchange.close();
                    }
                });
                server.start();

                int port = server.getAddress().getPort();
                TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(secretToken, TEST_CHAT_ID);
                notifier.baseUrl = "http://127.0.0.1:" + port;
                notifier.setTimeouts(1, 1, 1, 10);

                // Capture stdout / stderr
                ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
                ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
                PrintStream origOut = System.out;
                PrintStream origErr = System.err;
                System.setOut(new PrintStream(outBytes));
                System.setErr(new PrintStream(errBytes));

                Exception caughtEx = null;
                try {
                    notifier.notify(null, "Test Leak Mode: " + mode);
                } catch (Exception ex) {
                    caughtEx = ex;
                } finally {
                    System.setOut(origOut);
                    System.setErr(origErr);
                    server.stop(0);
                }

                // Check sink 1: Exception getMessage()
                if (caughtEx != null && caughtEx.getMessage() != null && caughtEx.getMessage().contains(secretToken)) {
                    System.err.println("FAIL: Token leak in getMessage() for mode " + mode);
                    allModesClean = false;
                }
                // Check sink 2: Cause chain
                Throwable cause = (caughtEx != null) ? caughtEx.getCause() : null;
                while (cause != null) {
                    if (cause.getMessage() != null && cause.getMessage().contains(secretToken)) {
                        System.err.println("FAIL: Token leak in getCause() chain for mode " + mode);
                        allModesClean = false;
                    }
                    cause = cause.getCause();
                }
                // Check sink 3: Audit logs
                for (String logEntry : SecurityGuard.getInstance().getRecentAuditLogs(20)) {
                    if (logEntry.contains(secretToken)) {
                        System.err.println("FAIL: Token leak in SecurityGuard audit log for mode " + mode);
                        allModesClean = false;
                    }
                }
                // Check sink 4: stdout / stderr captures
                if (outBytes.toString(StandardCharsets.UTF_8).contains(secretToken) || errBytes.toString(StandardCharsets.UTF_8).contains(secretToken)) {
                    System.err.println("FAIL: Token leak in stdout/stderr for mode " + mode);
                    allModesClean = false;
                }
                // Check sink 5: Server request body and headers (token must only be in URI path)
                for (String body : requestBodies) {
                    if (body.contains(secretToken)) {
                        System.err.println("FAIL: Token leak in request body for mode " + mode);
                        allModesClean = false;
                    }
                }
                for (String headers : requestHeadersList) {
                    if (headers.contains(secretToken)) {
                        System.err.println("FAIL: Token leak in request headers for mode " + mode);
                        allModesClean = false;
                    }
                }
            }

            if (allModesClean) {
                System.out.println("PASS: testComprehensiveTokenLeakAcrossAllSinks passed across all 4 failure modes");
                passed++;
            } else {
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testComprehensiveTokenLeakAcrossAllSinks error: " + e.getMessage());
            failed++;
        }

        // Test 12: Hung Body Streaming Timeout (send headers immediately, hang on body)
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/bot" + TEST_TOKEN + "/sendMessage", exchange -> {
                try {
                    exchange.sendResponseHeaders(200, 1000); // Send headers immediately, promising 1000 bytes
                    OutputStream os = exchange.getResponseBody();
                    os.write("{\"ok\":true,".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    Thread.sleep(10000); // Hang indefinitely while streaming body
                    os.write("}".getBytes(StandardCharsets.UTF_8));
                } catch (Exception ignored) {} finally {
                    exchange.close();
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(TEST_TOKEN, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            // Budget 2s, per-attempt 1s
            notifier.setTimeouts(1, 1, 2, 20);

            long start = System.nanoTime();
            boolean threw = false;
            try {
                notifier.notify(null, "Test Hung Body Alert");
            } catch (Exception e) {
                threw = true;
            }
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            server.stop(0);

            if (threw && elapsedMs < 2500) {
                System.out.println("PASS: testOverallTimeoutBudgetHangingBodyServer timed out in " + elapsedMs + "ms (< 2500ms budget+margin)");
                passed++;
            } else {
                System.err.println("FAIL: testOverallTimeoutBudgetHangingBodyServer threw=" + threw + ", elapsedMs=" + elapsedMs);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testOverallTimeoutBudgetHangingBodyServer error: " + e.getMessage());
            failed++;
        }

        // Test 13: All channels fail -> background retry -> final "ALERT FAILED, call 112"
        try {
            Path tempFixture = Files.createTempFile("emg_all_fail_fixture_", ".json");
            String fixtureJson = "{\n"
                    + "  \"contacts\": [\n"
                    + "    {\"relation\": \"Dad\", \"name\": \"Dad\", \"phone\": \"919000000001\", \"contactAlias\": \"dad\"}\n"
                    + "  ]\n"
                    + "}\n";
            Files.writeString(tempFixture, fixtureJson, StandardCharsets.UTF_8);

            ContactBook.useFixture(tempFixture);
            EmergencyManager.reset();
            EmergencyManager.useFixture(tempFixture);
            EmergencyManager.setAsyncDispatch(false);
            EmergencyManager.setFallbackRetryDelayMs(50); // fast test delay

            FakeSystemActions fake = new FakeSystemActions();
            EmergencyManager.setSystemActions(fake);

            AtomicInteger tgAttempts = new AtomicInteger(0);
            EmergencyManager.setTelegramNotifier((target, msg) -> {
                tgAttempts.incrementAndGet();
                throw new IOException("Simulated persistent Telegram failure");
            });
            EmergencyManager.setNotifier((target, msg) -> {
                throw new IOException("Simulated WhatsApp failure");
            });

            EmergencyManager.broadcastEmergency("Test All Fail");

            // Wait for background fallback retry thread (50ms delay + margin)
            Thread.sleep(200);

            Files.deleteIfExists(tempFixture);
            EmergencyManager.resetNotifier();
            EmergencyManager.setFallbackRetryDelayMs(30000); // restore default

            boolean retried = tgAttempts.get() >= 2;
            boolean finalAlertSpoken = fake.lastSpoken != null && fake.lastSpoken.contains("ALERT FAILED, call 112");

            if (retried && finalAlertSpoken) {
                System.out.println("PASS: testAllChannelsFailBackgroundRetry retried Telegram and spoke final 112 alert");
                passed++;
            } else {
                System.err.println("FAIL: testAllChannelsFailBackgroundRetry retried=" + retried + " (attempts=" + tgAttempts.get() + "), spoken=" + fake.lastSpoken);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testAllChannelsFailBackgroundRetry error: " + e.getMessage());
            failed++;
        }

        System.out.println("TelegramEmergencyNotifierTest: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
