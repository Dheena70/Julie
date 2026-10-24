package chatbot;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * VoiceManager - Continuous conversation + Wake word + Sleep mode
 * Iron Man style voice control connected to full ChatEngine + Tool calling.
 */
public class VoiceManager {

    public enum State {
        SLEEPING,           // Waiting for "Jarvis"
        ACTIVE              // Continuous conversation mode
    }

    private static final VoiceManager INSTANCE = new VoiceManager();
    private static final String VOICE_SESSION_ID = "voice-session-jarvis";

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile State state = State.SLEEPING;
    private int consecutiveSilenceCount = 0;
    private ExecutorService executor;

    private VoiceManager() {}

    public static VoiceManager getInstance() {
        return INSTANCE;
    }

    public State getState() {
        return state;
    }

    public synchronized void start() {
        if (running.get()) return;
        running.set(true);
        state = State.SLEEPING;
        consecutiveSilenceCount = 0;

        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Jarvis-Voice-Thread");
            t.setDaemon(true);
            return t;
        });

        executor.submit(this::voiceLoop);
        System.out.println("[VoiceManager] Started. Waiting for wake word \"Jarvis\"...");
        SystemController.speak("Voice systems online. Awaiting your command, Sir.");
    }

    public synchronized void stop() {
        running.set(false);
        state = State.SLEEPING;
        consecutiveSilenceCount = 0;
        if (executor != null) {
            executor.shutdownNow();
        }
        System.out.println("[VoiceManager] Stopped.");
    }

    public void forceSleep() {
        state = State.SLEEPING;
        consecutiveSilenceCount = 0;
        SystemController.speak("Going to sleep, Sir. Call me when you need me.");
    }

    public void wakeUp() {
        state = State.ACTIVE;
        consecutiveSilenceCount = 0;
        // SystemController.pauseMedia(); // disabled auto-pause
        SystemController.speak("At your service, Sir.");
        System.out.println("[VoiceManager] Wake signal received → ACTIVE mode");
    }

    private void voiceLoop() {
        while (running.get()) {
            try {
                if (state == State.SLEEPING) {
                    // Listen for wake word only
                    String heard = SystemController.listenOnce(4);
                    if (heard != null && isWakeWord(heard)) {
                        state = State.ACTIVE;
                        consecutiveSilenceCount = 0;
                        SystemController.speak("At your service, Sir.");
                        System.out.println("[VoiceManager] Wake word detected → ACTIVE mode");
                    }
                } else {
                    // Continuous conversation mode
                    String heard = SystemController.listenOnce(8);

                    if (heard == null || heard.startsWith("ERROR") || "NO_SPEECH_DETECTED".equals(heard)) {
                        consecutiveSilenceCount++;
                        if (consecutiveSilenceCount >= 2) {
                            state = State.SLEEPING;
                            consecutiveSilenceCount = 0;
                            System.out.println("[VoiceManager] Inactivity detected (2 consecutive timeouts). Transitioned to quiet SLEEPING standby.");
                        }
                        continue;
                    }

                    consecutiveSilenceCount = 0;
                    String lower = heard.toLowerCase().trim();
                    System.out.println("[VoiceManager] User said: " + heard);

                    // Check for sleep command
                    if (isSleepCommand(lower)) {
                        forceSleep();
                        continue;
                    }

                    // Send to the chatbot brain
                    processVoiceCommand(heard);
                }

                Thread.sleep(300); // small breathing room
            } catch (Exception e) {
                System.err.println("[VoiceManager] Error: " + e.getMessage());
                try { Thread.sleep(1000); } catch (InterruptedException ignored) {}
            }
        }
    }

    private void processVoiceCommand(String userText) {
        try {
            System.out.println("[VoiceManager] Processing: " + userText);

            // Call the real shared brain (ChatEngine + Tool calling)
            String reply = ChatbotServer.processUserMessage(userText, VOICE_SESSION_ID);

            if (reply == null || reply.isBlank()) {
                reply = "Done, Sir.";
            }

            // Clean reply a bit before speaking
            String speakText = reply
                    .replaceAll("\\*\\*", "")
                    .replaceAll("`[^`]*`", "")
                    .replaceAll("\\[ACTION:[^\\]]+\\]", "")
                    .replaceAll("\\n+", ". ")
                    .trim();

            if (speakText.length() > 450) {
                speakText = speakText.substring(0, 450) + "...";
            }

            System.out.println("[VoiceManager] Reply: " + speakText);
            SystemController.speak(speakText);

        } catch (Exception e) {
            System.err.println("[VoiceManager] processVoiceCommand error: " + e.getMessage());
            SystemController.speak("I ran into a small problem, Sir.");
            e.printStackTrace();
        }
    }

    private boolean isWakeWord(String text) {
        if (text == null) return false;
        String t = text.toLowerCase().trim();

        // Exact or strong matches only (reduces false triggers)
        String[] strongWake = {
            "jarvis", "hey jarvis", "ok jarvis", "okay jarvis",
            "hello jarvis", "hi jarvis", "yo jarvis"
        };

        for (String w : strongWake) {
            if (t.equals(w) || t.startsWith(w + " ") || t.endsWith(" " + w)) {
                return true;
            }
        }

        // Also accept very short clear "Jarvis" variants
        if (t.equals("jarvis") || t.equals("javis") || t.equals("jervis")) {
            return true;
        }

        return false;
    }

    private boolean isSleepCommand(String text) {
        if (text == null) return false;
        String t = text.toLowerCase().trim();
        String[] sleepPhrases = {
            "go to sleep", "that's all", "thats all", "goodbye jarvis",
            "good bye jarvis", "sleep now", "standby", "jarvis sleep",
            "you can sleep", "rest now", "that's enough"
        };
        for (String p : sleepPhrases) {
            if (t.contains(p)) return true;
        }
        return false;
    }
}
