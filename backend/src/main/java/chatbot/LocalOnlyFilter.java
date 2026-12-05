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
        String fetchSite = ex.getRequestHeaders().getFirst("Sec-Fetch-Site");

        String lowerHost = host != null ? host.trim().toLowerCase() : "";
        boolean hostOk = !lowerHost.isEmpty() && (
            hosts.contains(lowerHost) ||
            lowerHost.matches("^(localhost|127\\.0\\.0\\.1)(:\\d{1,5})?$")
        );

        boolean originOk = (origin == null || origins.contains(origin.toLowerCase()));
        boolean fetchSiteOk = (fetchSite == null || !"cross-site".equalsIgnoreCase(fetchSite.trim()));

        if (!hostOk || !originOk || !fetchSiteOk) {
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
