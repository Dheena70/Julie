package chatbot;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Set;

public class LocalOnlyFilter extends Filter {
    private final Set<String> hosts;
    private final Set<String> origins;

    public LocalOnlyFilter(int port) {
        this.hosts = Set.of(
            "localhost:" + port,
            "127.0.0.1:" + port,
            "localhost",
            "127.0.0.1"
        );
        this.origins = Set.of(
            "http://localhost:" + port,
            "http://127.0.0.1:" + port,
            "http://localhost:3030",
            "http://127.0.0.1:3030"
        );
    }

    @Override
    public void doFilter(HttpExchange ex, Chain chain) throws IOException {
        String host = ex.getRequestHeaders().getFirst("Host");
        String origin = ex.getRequestHeaders().getFirst("Origin");

        boolean hostOk = host != null && (
            hosts.contains(host.toLowerCase()) ||
            host.toLowerCase().startsWith("localhost:") ||
            host.toLowerCase().startsWith("127.0.0.1:")
        );

        boolean originOk = (origin == null || origins.contains(origin.toLowerCase()));

        if (!hostOk || !originOk) {
            ex.sendResponseHeaders(403, -1);
            ex.close();
            return;
        }

        chain.doFilter(ex);
    }

    @Override
    public String description() {
        return "local-only";
    }
}
