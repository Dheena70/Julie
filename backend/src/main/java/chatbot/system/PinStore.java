package chatbot.system;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * PinStore
 *
 * Implements PBKDF2-HMAC-SHA256 password hashing for step-up PIN authentication.
 * Formatted as iterations:saltB64:hashB64, following OWASP security standards (600,000 iterations default).
 */
public class PinStore {

    public static final int DEFAULT_ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_LENGTH_BITS = 256;
    private static final File DEFAULT_PIN_FILE = new File("data/private/pin.hash");

    private volatile File pinFile = DEFAULT_PIN_FILE;

    private static final PinStore INSTANCE = new PinStore();
    public static PinStore getInstance() { return INSTANCE; }

    public void setPinFile(File file) {
        this.pinFile = file != null ? file : DEFAULT_PIN_FILE;
    }

    public File getPinFile() {
        return this.pinFile;
    }

    public boolean hasPin() {
        return pinFile != null && pinFile.exists() && pinFile.length() > 0;
    }

    public static String create(char[] pin, int iter) throws GeneralSecurityException {
        if (pin == null || pin.length == 0) {
            throw new IllegalArgumentException("PIN cannot be empty");
        }
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] hash = derive(pin, salt, iter);
        return iter + ":" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
    }

    public static boolean verify(char[] pin, String stored) {
        if (pin == null || stored == null || stored.isBlank()) {
            return false;
        }
        try {
            String[] parts = stored.trim().split(":");
            if (parts.length != 3) return false;
            int iter = Integer.parseInt(parts[0]);
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expectedHash = Base64.getDecoder().decode(parts[2]);
            byte[] actualHash = derive(pin, salt, iter);
            return MessageDigest.isEqual(expectedHash, actualHash);
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] derive(char[] pin, byte[] salt, int iter) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, iter, KEY_LENGTH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public synchronized void savePin(char[] pin, int iter) throws GeneralSecurityException, IOException {
        String record = create(pin, iter);
        if (pinFile.getParentFile() != null && !pinFile.getParentFile().exists()) {
            pinFile.getParentFile().mkdirs();
        }
        Files.writeString(pinFile.toPath(), record + "\n", StandardCharsets.UTF_8);
    }

    public synchronized void savePin(char[] pin) throws GeneralSecurityException, IOException {
        savePin(pin, DEFAULT_ITERATIONS);
    }

    public synchronized boolean verifyPin(char[] pin) {
        if (!hasPin()) return false;
        try {
            String content = Files.readString(pinFile.toPath(), StandardCharsets.UTF_8).trim();
            return verify(pin, content);
        } catch (Exception e) {
            return false;
        }
    }
}
