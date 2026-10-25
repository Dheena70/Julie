package chatbot;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

public class StaticFileHandlerTest {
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

    private static int sendRawGet(int port, String path) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(2000);
            OutputStream out = socket.getOutputStream();
            String rawHttp = "GET " + path + " HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:" + port + "\r\n" +
                    "Connection: close\r\n\r\n";
            out.write(rawHttp.getBytes(StandardCharsets.US_ASCII));
            out.flush();

            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String statusLine = reader.readLine();
            if (statusLine != null && statusLine.startsWith("HTTP/1.1 ")) {
                String[] parts = statusLine.split(" ");
                if (parts.length >= 2) {
                    return Integer.parseInt(parts[1]);
                }
            }
        }
        return -1;
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        server.createContext("/", new StaticFileHandler("public"));
        server.start();

        try {
            // 1. Normal file exists -> 200
            int code1 = sendRawGet(port, "/index.html");
            check("Valid public file returns 200", code1 == 200);

            // 2. Direct parent traversal -> 404
            int code2 = sendRawGet(port, "/../jarvis_vault.enc");
            check("Direct /../ traversal blocked (404)", code2 == 404);

            // 3. URL-encoded dot-dot (%2e%2e) -> 404
            int code3 = sendRawGet(port, "/%2e%2e/jarvis_vault.enc");
            check("Encoded /%2e%2e/ traversal blocked (404)", code3 == 404);

            // 4. Windows backslash (%5C) -> 404
            int code4 = sendRawGet(port, "/..%5Cjarvis_vault.enc");
            check("Windows backslash /..%5C traversal blocked (404)", code4 == 404);

            // 5. Nested double parent traversal -> 404
            int code5 = sendRawGet(port, "/public/../../gemini_key.txt");
            check("Nested /public/../../ traversal blocked (404)", code5 == 404);

            // 6. Deep encoded traversal -> 404
            int code6 = sendRawGet(port, "/%2e%2e/%2e%2e/gemini_key.txt");
            check("Deep encoded traversal blocked (404)", code6 == 404);

            System.out.println("\nStaticFileHandler Tests: " + passed + " passed, " + failed + " failed.");
            if (failed > 0) {
                System.exit(1);
            }
        } finally {
            server.stop(0);
        }
    }
}
