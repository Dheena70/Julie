package chatbot;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;

public class LocalOnlyFilterTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String label, boolean condition) {
        if (condition) {
            System.out.println("[PASS] " + label);
            passed++;
        } else {
            System.err.println("[FAIL] " + label);
            failed++;
        }
    }

    public static void main(String[] args) throws Exception {
        // Spin up ephemeral test server on an open port
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        LocalOnlyFilter filter = new LocalOnlyFilter(port);

        HttpContext ctx = server.createContext("/test", exchange -> {
            byte[] msg = "OK".getBytes();
            exchange.sendResponseHeaders(200, msg.length);
            exchange.getResponseBody().write(msg);
            exchange.close();
        });
        ctx.getFilters().add(filter);
        server.start();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();

        try {
            String baseUrl = "http://127.0.0.1:" + port + "/test";

            // 1. Normal local request without Origin -> 200
            HttpRequest r1 = HttpRequest.newBuilder().uri(URI.create(baseUrl)).GET().build();
            HttpResponse<String> res1 = client.send(r1, HttpResponse.BodyHandlers.ofString());
            check("Local request without Origin passes (200)", res1.statusCode() == 200);

            // 2. Allowed frontend origin (port 3030) -> 200
            HttpRequest r2 = HttpRequest.newBuilder().uri(URI.create(baseUrl))
                    .header("Origin", "http://localhost:3030")
                    .GET().build();
            HttpResponse<String> res2 = client.send(r2, HttpResponse.BodyHandlers.ofString());
            check("Allowed frontend origin http://localhost:3030 passes (200)", res2.statusCode() == 200);

            // 3. Allowed frontend IP origin -> 200
            HttpRequest r3 = HttpRequest.newBuilder().uri(URI.create(baseUrl))
                    .header("Origin", "http://127.0.0.1:3030")
                    .GET().build();
            HttpResponse<String> res3 = client.send(r3, HttpResponse.BodyHandlers.ofString());
            check("Allowed frontend origin http://127.0.0.1:3030 passes (200)", res3.statusCode() == 200);

            // 4. Evil origin -> 403 Forbidden
            HttpRequest r4 = HttpRequest.newBuilder().uri(URI.create(baseUrl))
                    .header("Origin", "https://evil.com")
                    .GET().build();
            HttpResponse<String> res4 = client.send(r4, HttpResponse.BodyHandlers.ofString());
            check("Evil origin blocked with 403 Forbidden", res4.statusCode() == 403);

            // 5. Host spoofing / DNS rebinding simulation -> 403 Forbidden (tested via raw socket)
            try (Socket s = new Socket("127.0.0.1", port);
                 OutputStream out = s.getOutputStream();
                 BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()))) {
                out.write(("GET /test HTTP/1.1\r\nHost: evil.com\r\nConnection: close\r\n\r\n").getBytes());
                out.flush();
                String statusLine = in.readLine();
                check("Host header spoof blocked with 403 Forbidden", statusLine != null && statusLine.contains("403"));
            }

        } finally {
            server.stop(0);
        }

        System.out.println("\nLocalOnlyFilter Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed == 0 ? 0 : 1);
    }
}
