package chatbot.system;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;

/**
 * Captures a live JPEG photo directly from the laptop's front webcam using ffmpeg
 * (falling back to OpenCV via Python if needed) and optionally verifies against
 * enrolled owner face embeddings.
 */
public final class WebcamCaptureHelper {

    private static final String WINGET_FFMPEG =
            "C:\\Users\\ELCOT\\AppData\\Local\\Microsoft\\WinGet\\Packages\\"
            + "Gyan.FFmpeg.Shared_Microsoft.Winget.Source_8wekyb3d8bbwe\\"
            + "ffmpeg-9.0.1-full_build-shared\\bin\\ffmpeg.exe";

    private static final String PYTHON_BIN =
            "C:\\Users\\ELCOT\\AppData\\Local\\Programs\\Python\\Python311\\python.exe";

    private static final String[] CAMERA_NAMES = {
        "HP True Vision HD Camera",
        "HP TrueVision HD Camera",
        "HP TrueVision HD",
        "Integrated Camera",
        "USB2.0 HD UVC WebCam",
        "HD Webcam",
        "Webcam"
    };

    private WebcamCaptureHelper() {}

    private static String resolveFfmpeg() {
        if (new File(WINGET_FFMPEG).exists()) return WINGET_FFMPEG;
        return "ffmpeg";
    }

    private static String resolvePython() {
        if (new File(PYTHON_BIN).exists()) return PYTHON_BIN;
        return "python";
    }

    /** Captures a live webcam frame to a temporary JPEG file, or null on failure. */
    public static File captureWebcamFile() {
        if (Boolean.getBoolean("jarvis.test")) return null;
        try {
            File outFile = Files.createTempFile("jarvis_user_cam_", ".jpg").toFile();
            String outPath = outFile.getAbsolutePath();
            String ffmpeg = resolveFfmpeg();

            for (String cam : CAMERA_NAMES) {
                ShellRunner.exec(List.of(
                        ffmpeg, "-y", "-f", "dshow",
                        "-video_size", "1280x720",
                        "-i", "video=" + cam,
                        "-vframes", "1", "-q:v", "2",
                        outPath
                ), Duration.ofSeconds(6));
                if (outFile.exists() && outFile.length() > 3000) {
                    return outFile;
                }

                ShellRunner.exec(List.of(
                        ffmpeg, "-y", "-f", "dshow",
                        "-i", "video=" + cam,
                        "-vframes", "1", "-q:v", "2",
                        outPath
                ), Duration.ofSeconds(6));
                if (outFile.exists() && outFile.length() > 3000) {
                    return outFile;
                }
            }

            // OpenCV Python fallback
            ShellRunner.exec(List.of(
                    resolvePython(), "-c",
                    "import cv2,sys; cap=cv2.VideoCapture(0); ok,f=cap.read(); cap.release(); sys.exit(0 if ok and cv2.imwrite(sys.argv[1], f) else 1)",
                    outPath
            ), Duration.ofSeconds(8));
            if (outFile.exists() && outFile.length() > 3000) {
                return outFile;
            }
            outFile.delete();
        } catch (Exception ignored) {}
        return null;
    }

    /** Verifies captured photo against enrolled owner embeddings and returns a concise caption suffix. */
    public static String verifyOwnerFaceSummary(File photoFile) {
        if (photoFile == null || !photoFile.exists() || Boolean.getBoolean("jarvis.test")) {
            return "";
        }
        try {
            Path script = Paths.get("voice", "face_auth.py");
            if (!Files.exists(script)) script = Paths.get("backend", "voice", "face_auth.py");
            Path emb = Paths.get("data", "private", "owner_face_embeddings.json");
            if (!Files.exists(emb)) emb = Paths.get("backend", "data", "private", "owner_face_embeddings.json");
            if (!Files.exists(script) || !Files.exists(emb)) return "";

            ShellRunner.Result res = ShellRunner.exec(List.of(
                    resolvePython(),
                    script.toAbsolutePath().toString(),
                    "verify",
                    photoFile.getAbsolutePath(),
                    "--embeddings",
                    emb.toAbsolutePath().toString()
            ), Duration.ofSeconds(8));

            String raw = res.output() != null ? res.output().trim() : "";
            int idx = raw.indexOf('{');
            if (idx >= 0) {
                JsonObject obj = JsonParser.parseString(raw.substring(idx)).getAsJsonObject();
                boolean match = obj.has("match") && obj.get("match").getAsBoolean();
                String status = obj.has("status") ? obj.get("status").getAsString() : "";
                String score = obj.has("score") && !obj.get("score").isJsonNull()
                        ? String.format(java.util.Locale.ROOT, "%.2f", obj.get("score").getAsDouble()) : "";
                if (match) {
                    return "(Face check: Owner verified" + (score.isEmpty() ? "" : ", score=" + score) + ")";
                }
                if ("CAMERA_DARK_OR_COVERED".equals(status)) {
                    return "(Face check: Camera is dark/covered)";
                }
                if ("NO_FACE".equals(status)) {
                    return "(Face check: No face visible in frame)";
                }
                return "(Face check: UNRECOGNIZED PERSON" + (score.isEmpty() ? "" : ", score=" + score) + ")";
            }
        } catch (Exception ignored) {}
        return "";
    }
}
