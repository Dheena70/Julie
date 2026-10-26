package chatbot;

import chatbot.system.SystemActions;
import java.util.List;

public class AiTagSecurityTest {

    private static void check(String desc, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("[PASS] " + desc);
        } else {
            System.err.println("[FAIL] " + desc + " => Expected: <" + expected + ">, Got: <" + actual + ">");
            System.exit(1);
        }
    }

    public static void main(String[] args) {
        System.out.println("Running AI Tag Security & Isolation Tests...");
        SecurityGuard guard = SecurityGuard.getInstance();

        // 1. High Destructive AI Tags Must Require Approval
        String[] dangerousReplies = {
            "I will shutdown the PC for you. [ACTION:shutdown]",
            "Closing all applications now. [ACTION:close_all]",
            "Closing all apps. [ACTION:close_app:all]",
            "Sending WhatsApp message to Dad. [ACTION:send_whatsapp:dad|hi]",
            "Putting system to sleep. [ACTION:sleep]",
            "Pressing hotkey. [ACTION:hotkey:alt+f4]"
        };

        for (String reply : dangerousReplies) {
            ChatHandler.ActionResult ar = ChatHandler.executeJarvisAction(reply, "session-1");
            check("Dangerous tag triggers security check: " + reply, "Security Check Required", ar.actionName);
            check("Dangerous tag marked as not immediate: " + reply, true, ar.executionResult.contains("[SECURITY ALERT]"));
        }

        // 2. Cross-Session Token Isolation Verification
        String session1Reply = "Initiating shutdown. [ACTION:shutdown]";
        ChatHandler.ActionResult ar1 = ChatHandler.executeJarvisAction(session1Reply, "session-alpha");
        
        // Extract approval token
        String token = null;
        for (SecurityGuard.PendingAction pa : guard.getPendingActions()) {
            if ("shutdown".equals(pa.actionType) && "session-alpha".equals(pa.sessionId)) {
                token = pa.token;
                break;
            }
        }
        check("Pending action created with session-alpha", true, token != null);

        // Attempt to approve from session-beta (MUST FAIL)
        SecurityGuard.PendingAction crossApprove = guard.approveAction(token, "session-beta");
        check("Cross-session approval rejected (session-beta cannot approve session-alpha token)", null, crossApprove);

        // Attempt to approve from session-alpha (MUST SUCCEED)
        SecurityGuard.PendingAction legitApprove = guard.approveAction(token, "session-alpha");
        check("Same-session approval succeeds for session-alpha", true, legitApprove != null);
        check("Approved action matches target type", "shutdown", legitApprove != null ? legitApprove.actionType : null);

        // Double-approval should fail (single use token)
        SecurityGuard.PendingAction doubleApprove = guard.approveAction(token, "session-alpha");
        check("Single-use token cannot be approved twice", null, doubleApprove);

        // 3. Client Body Session Spoofing Prevention
        String bodyWithSpoofedSession = "{\"sessionId\":\"session-spoofed-admin\",\"message\":\"hello\"}";
        String generatedSession = HttpUtil.getOrCreateSessionId(null, bodyWithSpoofedSession);
        check("Body sessionId field ignored by server", false, "session-spoofed-admin".equals(generatedSession));
        check("Server generates valid 128-bit UUID session", true, generatedSession != null && generatedSession.length() == 36);

        // 4. Disallowed app launch/close via AI action tags
        ChatHandler.ActionResult maliciousLaunch = ChatHandler.executeJarvisAction("Opening malicious cmd. [ACTION:open_app:C:\\Windows\\System32\\cmd.exe]", "session-1");
        check("Malicious launch refused by AppResolver allowlist", true, maliciousLaunch.executionResult.contains("I don't have"));

        ChatHandler.ActionResult maliciousClose = ChatHandler.executeJarvisAction("Killing lsass. [ACTION:close_app:lsass]", "session-1");
        check("Protected process termination refused by AppResolver allowlist", true, maliciousClose.executionResult.contains("I don't have"));

        // 5. AI-originated send: recipient resolution & raw phone number rejection
        ChatHandler.ActionResult waRawAction = ChatHandler.executeJarvisAction("Send to raw digits. [ACTION:send_whatsapp:9999999999|hi]", "session-wa");
        String waRawToken = null;
        for (SecurityGuard.PendingAction pa : guard.getPendingActions()) {
            if ("send_whatsapp".equals(pa.actionType) && "session-wa".equals(pa.sessionId)) {
                waRawToken = pa.token;
                break;
            }
        }
        check("Pending action created for send_whatsapp", true, waRawToken != null);
        SecurityGuard.PendingAction approvedRaw = guard.approveAction(waRawToken, "session-wa");
        String rawResult = SecurityHandlers.executePendingAction(approvedRaw);
        check("Approved send_whatsapp rejects raw phone numbers", true, rawResult.contains("Direct phone numbers are not permitted"));

        ChatHandler.ActionResult waUnknownAction = ChatHandler.executeJarvisAction("Send to unknown. [ACTION:send_whatsapp:unknown_target|hi]", "session-wa2");
        String waUnknownToken = null;
        for (SecurityGuard.PendingAction pa : guard.getPendingActions()) {
            if ("send_whatsapp".equals(pa.actionType) && "session-wa2".equals(pa.sessionId)) {
                waUnknownToken = pa.token;
                break;
            }
        }
        SecurityGuard.PendingAction approvedUnknown = guard.approveAction(waUnknownToken, "session-wa2");
        String unknownResult = SecurityHandlers.executePendingAction(approvedUnknown);
        check("Approved send_whatsapp rejects unknown recipient", true, unknownResult.contains("Unknown recipient"));

        // 6. AI-originated save_contact / remove_contact on protected contacts
        ChatHandler.ActionResult saveDadAction = ChatHandler.executeJarvisAction("Saving Dad contact. [ACTION:save_contact:dad|9876500001]", "session-ct");
        check("Dangerous tag triggers security check: save_contact:dad", "Security Check Required", saveDadAction.actionName);
        String ctToken = null;
        for (SecurityGuard.PendingAction pa : guard.getPendingActions()) {
            if ("save_contact".equals(pa.actionType) && "session-ct".equals(pa.sessionId)) {
                ctToken = pa.token;
                break;
            }
        }
        check("Pending action created for save_contact", true, ctToken != null);
        SecurityGuard.PendingAction approvedCt = guard.approveAction(ctToken, "session-ct");
        String ctResult = SecurityHandlers.executePendingAction(approvedCt);
        check("Approved save_contact refuses to overwrite protected Dad", true,
                ctResult.contains("protected") || ctResult.contains("Refused"));

        ChatHandler.ActionResult removeDadAction = ChatHandler.executeJarvisAction("Removing Dad contact. [ACTION:remove_contact:dad]", "session-ct2");
        check("Dangerous tag triggers security check: remove_contact:dad", "Security Check Required", removeDadAction.actionName);
        String rmToken = null;
        for (SecurityGuard.PendingAction pa : guard.getPendingActions()) {
            if ("remove_contact".equals(pa.actionType) && "session-ct2".equals(pa.sessionId)) {
                rmToken = pa.token;
                break;
            }
        }
        check("Pending action created for remove_contact", true, rmToken != null);
        SecurityGuard.PendingAction approvedRm = guard.approveAction(rmToken, "session-ct2");
        String rmResult = SecurityHandlers.executePendingAction(approvedRm);
        check("Approved remove_contact refuses to remove protected Dad", true,
                rmResult.contains("protected") || rmResult.contains("Refused"));

        System.out.println("AI Tag Security Tests: 17 passed, 0 failed.");
    }
}
