package chatbot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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

        // Test 7: Token Leak Prevention Guarantee
        try {
            String rawSecretToken = "TOP_SECRET_BOT_TOKEN_DO_NOT_LEAK_XYZ123";
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/bot" + rawSecretToken + "/sendMessage", exchange -> {
                byte[] response = "500 Server Error".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(500, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
            server.start();

            int port = server.getAddress().getPort();
            TelegramEmergencyNotifier notifier = new TelegramEmergencyNotifier(rawSecretToken, TEST_CHAT_ID);
            notifier.baseUrl = "http://127.0.0.1:" + port;
            notifier.setRetryDelayMs(10);

            String caughtMessage = "";
            try {
                notifier.notify(null, "Testing Leak Protection");
            } catch (Exception ex) {
                caughtMessage = ex.getMessage();
            }
            server.stop(0);

            boolean leakInException = caughtMessage != null && caughtMessage.contains(rawSecretToken);
            boolean leakInAudit = false;
            for (String logEntry : SecurityGuard.getInstance().getRecentAuditLogs(100)) {
                if (logEntry.contains(rawSecretToken)) {
                    leakInAudit = true;
                    break;
                }
            }

            if (!leakInException && !leakInAudit) {
                System.out.println("PASS: testTokenNeverLeaks verified token absent from exception and audit logs");
                passed++;
            } else {
                System.err.println("FAIL: testTokenNeverLeaks detected token leak! inEx=" + leakInException + ", inAudit=" + leakInAudit);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testTokenNeverLeaks setup error: " + e.getMessage());
            failed++;
        }

        // Test 8: Order: Telegram first, then WhatsApp second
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

            List<String> dispatchOrder = Collections.synchronizedList(new ArrayList<>());
            EmergencyManager.setTelegramNotifier((target, msg) -> {
                dispatchOrder.add("telegram");
            });
            EmergencyManager.setNotifier((target, msg) -> {
                dispatchOrder.add("whatsapp:" + target);
            });

            String broadcastResult = EmergencyManager.broadcastEmergency("Test SOS Dual Channel");

            Files.deleteIfExists(tempFixture);
            EmergencyManager.resetNotifier();

            boolean orderOk = dispatchOrder.size() == 3
                    && dispatchOrder.get(0).equals("telegram")
                    && dispatchOrder.get(1).startsWith("whatsapp:")
                    && dispatchOrder.get(2).startsWith("whatsapp:");

            boolean replyMentionsTelegram = broadcastResult.contains("Telegram Emergency Channel: DELIVERED");
            boolean replyMentions112 = broadcastResult.contains("112");

            if (orderOk && replyMentionsTelegram && replyMentions112) {
                System.out.println("PASS: testOrderTelegramFirstThenWhatsApp delivered in strict order with 112 guidance");
                passed++;
            } else {
                System.err.println("FAIL: testOrderTelegramFirstThenWhatsApp orderOk=" + orderOk + " (order=" + dispatchOrder + "), reply=" + broadcastResult);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testOrderTelegramFirstThenWhatsApp error: " + e.getMessage());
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

            boolean waRan = whatsAppCalls.contains("919000000001");
            boolean reportFailedTg = broadcastResult.contains("Telegram Emergency Channel: FAILED");

            if (waRan && reportFailedTg) {
                System.out.println("PASS: testTelegramFailWhatsAppContinues WhatsApp ran despite Telegram failure");
                passed++;
            } else {
                System.err.println("FAIL: testTelegramFailWhatsAppContinues waRan=" + waRan + ", report=" + broadcastResult);
                failed++;
            }
        } catch (Exception e) {
            System.err.println("FAIL: testTelegramFailWhatsAppContinues error: " + e.getMessage());
            failed++;
        }

        System.out.printf("TelegramEmergencyNotifierTest: %d passed, %d failed%n", passed, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
