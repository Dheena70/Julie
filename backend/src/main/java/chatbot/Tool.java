package chatbot;

import java.util.Map;
import java.util.function.Function;

/**
 * Represents one capability (tool) that Jarvis can use.
 * The LLM decides when to call a tool and with what arguments.
 */
public class Tool {

    public final String name;           // e.g. "open_app"
    public final String description;    // What this tool does (for the LLM)
    public final String parametersJson; // JSON Schema of the parameters
    public final Function<Map<String, String>, String> executor; // Actual Java code that runs

    public Tool(String name, String description, String parametersJson,
                Function<Map<String, String>, String> executor) {
        this.name = name;
        this.description = description;
        this.parametersJson = parametersJson;
        this.executor = executor;
    }

    /** Execute the tool with the given arguments and return the result as text. */
    public String run(Map<String, String> args) {
        try {
            return executor.apply(args);
        } catch (Exception e) {
            return "ERROR executing tool '" + name + "': " + e.getMessage();
        }
    }
}
