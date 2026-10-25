package chatbot.system;

import java.io.File;
import java.util.List;
import java.util.Optional;

public class VideoEditPlanner {

    public static class PlanResult {
        public final boolean valid;
        public final String reason;
        public final File inputFile;
        public final File outputFile;
        public final List<String> commandArgs;

        public PlanResult(boolean valid, String reason, File inputFile, File outputFile, List<String> commandArgs) {
            this.valid = valid;
            this.reason = reason;
            this.inputFile = inputFile;
            this.outputFile = outputFile;
            this.commandArgs = commandArgs;
        }

        public static PlanResult reject(String reason) {
            return new PlanResult(false, reason, null, null, List.of());
        }

        public static PlanResult allow(File in, File out, List<String> args) {
            return new PlanResult(true, "OK", in, out, args);
        }
    }

    public static PlanResult plan(String rawInputPath, String instruction) {
        return PlanResult.reject("Skeleton unimplemented"); // SKELETON: will fail tests
    }
}
