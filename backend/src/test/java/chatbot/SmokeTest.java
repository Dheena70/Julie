package chatbot;

import chatbot.system.AppResolver;
import chatbot.system.UriGuard;
import java.util.Map;

public class SmokeTest {

    public static void main(String[] args) throws Exception {
        if (!"true".equalsIgnoreCase(System.getProperty("smoke"))) {
            System.out.println("[SKIP] SmokeTest (opt-in with -Dsmoke=true)");
            return;
        }

        System.out.println("Running Live Smoke Tests...");

        // 1. All URL and URI entries in apps.tsv pass UriGuard
        AppResolver resolver = AppResolver.getInstance();
        for (Map.Entry<String, AppResolver.AppEntry> e : resolver.getAll().entrySet()) {
            AppResolver.AppEntry entry = e.getValue();
            if ("url".equals(entry.type()) || "uri".equals(entry.type())) {
                boolean allowed = UriGuard.isAllowed(entry.launchTarget());
                if (!allowed) {
                    System.err.println("[FAIL] App " + entry.alias() + " target rejected by UriGuard: " + entry.launchTarget());
                    System.exit(1);
                }
                System.out.println("[PASS] UriGuard validated " + entry.alias() + " -> " + entry.launchTarget());
            }
        }

        // 2. Launch valid app: calculator
        String calcReply = SystemController.launchApp("calculator");
        System.out.println("launchApp('calculator') => " + calcReply);
        if (!calcReply.contains("Launching calculator")) {
            System.err.println("[FAIL] launchApp calculator failed");
            System.exit(1);
        }

        // 3. Close calculator (safe, no unsaved notepad killed)
        Thread.sleep(1000);
        String closeCalc = SystemController.closeApp("calculator");
        System.out.println("closeApp('calculator') => " + closeCalc);

        // 4. Malicious path refused by SystemController
        String malReply = SystemController.launchApp("C:\\Windows\\System32\\cmd.exe");
        System.out.println("launchApp('C:\\Windows\\System32\\cmd.exe') => " + malReply);
        if (!malReply.contains("I don't have")) {
            System.err.println("[FAIL] Malicious launchApp was not refused!");
            System.exit(1);
        }

        // 5. Close all apps requires confirmation
        ChatEngine engine = new ChatEngine("data/intents.csv");
        ChatEngine.ChatResult closeAllResult = engine.getResponse("close all apps");
        System.out.println("getResponse('close all apps') => " + closeAllResult.reply);
        if (!closeAllResult.reply.toLowerCase().contains("confirm")) {
            System.err.println("[FAIL] close all apps did not prompt for confirmation!");
            System.exit(1);
        }

        // 6. Protected Antigravity IDE close refused
        ChatEngine.ChatResult antiResult = engine.getResponse("close antigravity");
        System.out.println("getResponse('close antigravity') => " + antiResult.reply);
        if (!antiResult.reply.toLowerCase().contains("protected") && !antiResult.reply.toLowerCase().contains("can't close")) {
            System.err.println("[FAIL] close antigravity was not protected!");
            System.exit(1);
        }

        System.out.println("\nAll Smoke Tests Passed Successfully!");
    }
}
