package com.championship.predictor.pc;

import com.championship.predictor.core.data.PredictorFacade;
import com.championship.predictor.core.model.PredictorConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * Local Java Web App server for PC — shares 100% of the :core prediction engine with Android
 * and mirrors the exact same 5-tab Championship analytics UI in the user's browser.
 */
public class PcWebServerApp {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static void main(String[] args) throws Exception {
        int requestedPort = 8080;
        boolean noBrowser = false;
        for (String arg : args) {
            if (arg.startsWith("--port=")) {
                requestedPort = Integer.parseInt(arg.substring("--port=".length()));
            } else if ("--no-browser".equals(arg)) {
                noBrowser = true;
            }
        }

        File storageDir = new File(System.getProperty("user.home"), ".championship-predictor");
        PredictorFacade facade = new PredictorFacade(storageDir);

        HttpServer server = bindAvailablePort(requestedPort);
        int actualPort = server.getAddress().getPort();

        // Static UI routes
        server.createContext("/", ex -> serveStatic(ex, "/web/index.html", "text/html; charset=UTF-8"));
        server.createContext("/styles.css", ex -> serveStatic(ex, "/web/styles.css", "text/css; charset=UTF-8"));
        server.createContext("/app.js", ex -> serveStatic(ex, "/web/app.js", "application/javascript; charset=UTF-8"));

        // Mirrored REST API backed by PredictorFacade
        server.createContext("/api/snapshot", ex -> {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            sendJson(ex, 200, facade.getDashboardSnapshot());
        });

        server.createContext("/api/sync", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            sendJson(ex, 200, facade.syncLiveData());
        });

        server.createContext("/api/favourite", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            JsonObject body = readJsonBody(ex);
            String teamId = body.has("teamId") ? body.get("teamId").getAsString() : "";
            sendJson(ex, 200, facade.setFavouriteTeam(teamId));
        });

        server.createContext("/api/config", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            String raw = readBodyString(ex);
            PredictorConfig cfg = GSON.fromJson(raw, PredictorConfig.class);
            sendJson(ex, 200, facade.updateConfig(cfg));
        });

        server.createContext("/api/injury", ex -> {
            String method = ex.getRequestMethod().toUpperCase();
            if ("POST".equals(method)) {
                JsonObject b = readJsonBody(ex);
                sendJson(ex, 200, facade.addCustomInjury(
                        str(b, "teamId", "birmingham"),
                        str(b, "playerName", "Unknown Player"),
                        str(b, "position", "MID"),
                        str(b, "status", "OUT"),
                        b.has("impactRating") ? b.get("impactRating").getAsInt() : 7,
                        str(b, "reason", "Injury")
                ));
            } else if ("DELETE".equals(method)) {
                String query = ex.getRequestURI().getQuery();
                String id = "";
                if (query != null && query.startsWith("id=")) {
                    id = query.substring(3);
                }
                sendJson(ex, 200, facade.removeInjury(id));
            } else {
                sendMethodNotAllowed(ex);
            }
        });

        server.createContext("/api/news", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            JsonObject b = readJsonBody(ex);
            sendJson(ex, 200, facade.addCustomNews(
                    str(b, "teamId", "birmingham"),
                    str(b, "headline", "Club update"),
                    str(b, "category", "MANAGER_CHANGE"),
                    b.has("sentimentImpact") ? b.get("sentimentImpact").getAsDouble() : 0.35
            ));
        });

        server.createContext("/api/odds", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            JsonObject b = readJsonBody(ex);
            sendJson(ex, 200, facade.updateFixtureOdds(
                    str(b, "fixtureId", ""),
                    str(b, "bookmaker", "Custom Bookie"),
                    b.has("homeWinOdds") ? b.get("homeWinOdds").getAsDouble() : 2.2,
                    b.has("drawOdds") ? b.get("drawOdds").getAsDouble() : 3.3,
                    b.has("awayWinOdds") ? b.get("awayWinOdds").getAsDouble() : 3.1
            ));
        });

        server.createContext("/api/reset", ex -> {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { sendMethodNotAllowed(ex); return; }
            sendJson(ex, 200, facade.resetDefaults());
        });

        server.setExecutor(Executors.newFixedThreadPool(6));
        server.start();

        String url = "http://localhost:" + actualPort;
        String lanIp = detectLanIp();
        System.out.println("============================================================");
        System.out.println("  EFL Championship Intelligent Predictor (PC Mirror)");
        System.out.println("  This PC:       " + url);
        System.out.println("  Local Wi-Fi:   http://" + lanIp + ":" + actualPort);
        System.out.println("  Press Ctrl+C in this window to stop the local server.");
        System.out.println("============================================================");

        if (!noBrowser) {
            openBrowser(url);
        }
    }

    private static HttpServer bindAvailablePort(int startPort) throws IOException {
        for (int p = startPort; p < startPort + 15; p++) {
            try {
                return HttpServer.create(new InetSocketAddress("0.0.0.0", p), 0);
            } catch (IOException ignored) {}
        }
        return HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
    }

    private static String detectLanIp() {
        try (java.net.DatagramSocket s = new java.net.DatagramSocket()) {
            s.connect(java.net.InetAddress.getByName("8.8.8.8"), 80);
            return s.getLocalAddress().getHostAddress();
        } catch (Exception e) {
            return "127.0.0.1";
        }
    }

    private static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
                return;
            }
        } catch (Exception ignored) {}
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                new ProcessBuilder("cmd", "/c", "start", url).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (Exception ignored) {}
    }

    private static void serveStatic(HttpExchange ex, String resourcePath, String contentType) throws IOException {
        try (InputStream is = PcWebServerApp.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                byte[] notFound = "Resource not found".getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(404, notFound.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(notFound); }
                return;
            }
            byte[] bytes = readAllBytes(is);
            ex.getResponseHeaders().set("Content-Type", contentType);
            ex.getResponseHeaders().set("Cache-Control", "no-cache");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        }
    }

    private static void sendJson(HttpExchange ex, int status, Object payload) throws IOException {
        byte[] bytes = GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
    }

    private static void sendMethodNotAllowed(HttpExchange ex) throws IOException {
        byte[] msg = "{\"error\":\"Method not allowed\"}".getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        ex.sendResponseHeaders(405, msg.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(msg); }
    }

    private static String readBodyString(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            return new String(readAllBytes(is), StandardCharsets.UTF_8);
        }
    }

    private static JsonObject readJsonBody(HttpExchange ex) throws IOException {
        String s = readBodyString(ex);
        if (s == null || s.trim().isEmpty()) return new JsonObject();
        return JsonParser.parseString(s).getAsJsonObject();
    }

    private static byte[] readAllBytes(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) >= 0) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
