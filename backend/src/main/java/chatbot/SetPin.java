package chatbot;

import chatbot.system.PinStore;
import java.util.Arrays;

/**
 * SetPin CLI
 *
 * Standalone owner utility to configure or update Jarvis step-up authentication PIN.
 * Securely enforces minimum 6 digits and hashes using PBKDF2-HMAC-SHA256 (600,000 iterations).
 * Refuses execution if secure console is unavailable (no echoing Scanner fallback).
 */
public class SetPin {

    public static void main(String[] args) {
        System.out.println("=== JARVIS SECURE PIN SETUP ===");
        System.out.println("Enforcing PBKDF2-HMAC-SHA256 (600,000 iterations) with salt.");

        if (System.console() == null) {
            System.err.println("Error: Secure console is not available. PIN cannot be entered via pipe or IDE redirection to prevent shoulder-surfing/echo leaks. Please run in an interactive terminal.");
            System.exit(1);
        }

        try {
            char[] pin = System.console().readPassword("Enter new PIN (digits only, min 6 digits): ");

            if (pin == null || pin.length < 6) {
                System.err.println("Error: PIN must be at least 6 digits for security.");
                System.exit(1);
            }

            for (char c : pin) {
                if (!Character.isDigit(c)) {
                    System.err.println("Error: PIN must contain digits only.");
                    System.exit(1);
                }
            }

            char[] confirm = System.console().readPassword("Confirm new PIN: ");

            if (!Arrays.equals(pin, confirm)) {
                System.err.println("Error: PINs do not match.");
                System.exit(1);
            }

            PinStore.getInstance().savePin(pin);
            Arrays.fill(pin, '\0');
            Arrays.fill(confirm, '\0');

            System.out.println("PIN successfully set and hashed with PBKDF2-HMAC-SHA256 in data/private/pin.hash.");
        } catch (Exception e) {
            System.err.println("Failed to set PIN: " + e.getMessage());
            System.exit(1);
        }
    }
}
