package chatbot;

import java.io.File;
import java.util.Map;

/**
 * Unit and integration tests for MemoryVault (AES-GCM-256) and SecurityGuard (Zero-Trust sandbox).
 */
public class SecurityAndMemoryTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String desc, Object expected, Object actual) {
        boolean match = (expected == null && actual == null) || (expected != null && expected.equals(actual));
        if (match) {
            System.out.println("[PASS] " + desc);
            passed++;
        } else {
            System.err.println("[FAIL] " + desc + " => Expected: <" + expected + ">, Got: <" + actual + ">");
            failed++;
        }
    }

    public static void main(String[] args) throws Exception {
        java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("jarvis_test_sec_");
        try {
            MemoryVault.getInstance().setVaultFile(tempDir.resolve("jarvis_vault.enc").toFile());
            SecurityGuard.getInstance().setAuditLogFile(tempDir.resolve("security_audit.log").toFile());
            ContactBook.setDataFile(tempDir.resolve("all_contacts.json").toString());
            EmergencyManager.setDataFile(tempDir.resolve("emergency_contacts.json").toString());
        testMemoryVault();
        testSecurityGuard();
            testChatEngineIntegration();
        } finally {
            MemoryVault.getInstance().setVaultFile(null);
            SecurityGuard.getInstance().setAuditLogFile(null);
            ContactBook.resetDataFile();
            EmergencyManager.resetDataFile();
            try {
                java.nio.file.Files.walk(tempDir)
                    .sorted(java.util.Comparator.reverseOrder())
                    .map(java.nio.file.Path::toFile)
                    .forEach(File::delete);
            } catch (Exception ignored) {}
        }

        System.out.println("\nSecurity & Memory Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testMemoryVault() {
        MemoryVault vault = MemoryVault.getInstance();

        // 1. Remember and Recall
        vault.remember("favorite_music", "Anirudh Ravichander");
        check("Memory recall returns saved value", "Anirudh Ravichander", vault.recall("favorite_music"));

        vault.remember("user_pet", "Thor");
        check("Memory recall for pet", "Thor", vault.recall("user_pet"));

        // 2. Encryption on disk test
        File file = vault.getVaultFile();
        check("Encrypted vault file exists on disk", true, file.exists());
        check("Encrypted vault file has non-zero size", true, file.length() > 16);

        // 3. Natural Language Memory Learning
        String learnReply = vault.processNaturalLanguageMemory("remember that my sister name is Priya");
        check("Natural language memory learning confirmation", true, learnReply != null && learnReply.contains("Priya"));
        check("Derived memory key recall", "sister name is Priya", vault.recall("user_name") != null ? vault.recall("user_name") : vault.search("Priya").values().iterator().next());

        // 4. Natural Language Recall
        String recallReply = vault.processNaturalLanguageMemory("what do you remember about me?");
        check("Natural language memory recall", true, recallReply != null && recallReply.contains("Anirudh"));

        // 5. Context Summary for Gemini injection
        String summary = vault.getContextSummary();
        check("Context summary contains user memory", true, summary.contains("Anirudh Ravichander"));
    }

    private static void testSecurityGuard() {
        SecurityGuard guard = SecurityGuard.getInstance();

        // 1. Safe actions should be allowed immediately
        SecurityGuard.SecurityAssessment safe1 = guard.assessAction("battery", "");
        check("Battery action is SAFE", SecurityGuard.RiskLevel.SAFE, safe1.riskLevel);
        check("Battery action allowed immediately", true, safe1.allowedImmediately);

        SecurityGuard.SecurityAssessment safe2 = guard.assessAction("search_youtube", "leo songs");
        check("YouTube action is SAFE", SecurityGuard.RiskLevel.SAFE, safe2.riskLevel);
        check("YouTube action allowed immediately", true, safe2.allowedImmediately);

        // 1b. Safe Read-Only PowerShell allowlist
        SecurityGuard.SecurityAssessment psSafe1 = guard.assessAction("powershell", "Get-Date");
        check("Get-Date is SAFE", SecurityGuard.RiskLevel.SAFE, psSafe1.riskLevel);
        check("Get-Date allowed immediately", true, psSafe1.allowedImmediately);

        SecurityGuard.SecurityAssessment psSafe2 = guard.assessAction("powershell", "Get-Process | Select-Object -First 5");
        check("Get-Process is SAFE", SecurityGuard.RiskLevel.SAFE, psSafe2.riskLevel);
        check("Get-Process allowed immediately", true, psSafe2.allowedImmediately);

        // 1c. Default Deny: arbitrary shell command requires approval
        SecurityGuard.SecurityAssessment psDefaultDeny = guard.assessAction("powershell", "New-Item -Path C:\\test.txt -ItemType File");
        check("New-Item is HIGH_DESTRUCTIVE (default deny)", SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE, psDefaultDeny.riskLevel);
        check("New-Item NOT allowed immediately", false, psDefaultDeny.allowedImmediately);

        SecurityGuard.SecurityAssessment psChained = guard.assessAction("powershell", "Get-Date; Remove-Item C:\\test");
        check("Chained command is HIGH_DESTRUCTIVE", SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE, psChained.riskLevel);
        check("Chained command NOT allowed immediately", false, psChained.allowedImmediately);

        // 2. Destructive actions MUST be blocked and require human approval
        SecurityGuard.SecurityAssessment danger1 = guard.assessAction("powershell", "rmdir /s /q C:\\test");
        check("rmdir /s /q is HIGH_DESTRUCTIVE", SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE, danger1.riskLevel);
        check("rmdir /s /q NOT allowed immediately", false, danger1.allowedImmediately);
        check("Approval token generated", true, danger1.approvalToken != null && danger1.approvalToken.startsWith("sec_"));

        SecurityGuard.SecurityAssessment danger2 = guard.assessAction("powershell", "Remove-Item -Recurse -Force C:\\temp");
        check("Remove-Item -Recurse is HIGH_DESTRUCTIVE", SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE, danger2.riskLevel);
        check("Remove-Item -Recurse NOT allowed immediately", false, danger2.allowedImmediately);

        SecurityGuard.SecurityAssessment danger3 = guard.assessAction("delete_folder", "C:\\projects");
        check("delete_folder is HIGH_DESTRUCTIVE", SecurityGuard.RiskLevel.HIGH_DESTRUCTIVE, danger3.riskLevel);
        check("delete_folder NOT allowed immediately", false, danger3.allowedImmediately);

        // 3. Human Approval Workflow
        SecurityGuard.PendingAction approved = guard.approveAction(danger1.approvalToken);
        check("Pending action approved via valid token", true, approved != null);
        check("Approved action matches target command", "rmdir /s /q C:\\test", approved != null ? approved.parameter : null);

        // Double approval should fail (single-use token)
        SecurityGuard.PendingAction doubleApprove = guard.approveAction(danger1.approvalToken);
        check("Re-using token fails (single use)", null, doubleApprove);

        // 4. Human Rejection Workflow
        boolean rejected = guard.rejectAction(danger2.approvalToken);
        check("Pending action rejected via valid token", true, rejected);

        // 5. Audit Log verification
        var logs = guard.getRecentAuditLogs(10);
        check("Audit log records security events", true, !logs.isEmpty());

        // 6. Token Expiry via Clock Injection
        java.time.Instant start = java.time.Instant.parse("2026-10-25T10:00:00Z");
        guard.setClock(java.time.Clock.fixed(start, java.time.ZoneId.of("Asia/Kolkata")));
        SecurityGuard.SecurityAssessment expAssess = guard.assessAction("powershell", "Stop-Process -Name svchost");
        check("Pending action for expiry created", true, expAssess.approvalToken != null);

        // Advance clock by 4 minutes (not expired)
        guard.setClock(java.time.Clock.fixed(start.plusSeconds(240), java.time.ZoneId.of("Asia/Kolkata")));
        check("Token not expired at 4 min", false, guard.getPendingActions().stream().noneMatch(a -> a.token.equals(expAssess.approvalToken)));

        // Advance clock by 5 minutes + 1 sec (expired)
        guard.setClock(java.time.Clock.fixed(start.plusSeconds(301), java.time.ZoneId.of("Asia/Kolkata")));
        check("Token expired and cleaned up after 5 min", true, guard.getPendingActions().stream().noneMatch(a -> a.token.equals(expAssess.approvalToken)));
        check("Approve returns null on expired token", null, guard.approveAction(expAssess.approvalToken));

        guard.setClock(null);
    }

    private static void testChatEngineIntegration() {
        try {
            FakeSystemActions fake = new FakeSystemActions();
            ChatEngine engine = new ChatEngine("data/intents.csv", fake);

            // Test Natural Language Memory in ChatEngine
            ChatEngine.ChatResult res1 = engine.getResponse("remember my favorite car is Tesla Model S");
            check("ChatEngine catches remember command", "jarvis_memory", res1.intent);
            check("Memory saved in vault", "favorite car is Tesla Model S", MemoryVault.getInstance().recall("favorite_car"));

            // Test Security Audit Log Query
            ChatEngine.ChatResult res2 = engine.getResponse("show security audit logs");
            check("ChatEngine catches security audit query", "jarvis_security_audit", res2.intent);
            check("Audit trail returned in reply", true, res2.reply.contains("ZERO-TRUST SECURITY AUDIT TRAIL"));

            // Test Clipboard Secret Redaction
            fake.clipboardText = "my api key is AIzaSyFAKEFAKEFAKEFAKEFAKEFAKEFAKE12345 and card 4111 2222 3333 4444";
            ChatEngine.ChatResult resClip = engine.getResponse("read clipboard");
            check("Clipboard secret masked", false, resClip.reply.contains("AIzaSyFAKE"));
            check("Clipboard key masked with token", true, resClip.reply.contains("[REDACTED_API_KEY]"));
            check("Clipboard card masked", true, resClip.reply.contains("[REDACTED_CARD_NUMBER]"));

        } catch (Exception e) {
            System.err.println("ChatEngine test failed: " + e.getMessage());
            failed++;
        }
    }
}
