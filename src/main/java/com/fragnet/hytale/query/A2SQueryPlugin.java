package com.fragnet.hytale.query;

import com.hypixel.hytale.server.core.Options;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.fragnet.hytale.query.server.A2SQueryServer;

import javax.annotation.Nonnull;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class A2SQueryPlugin extends JavaPlugin {

    private static final String RELEASES_API = "https://api.github.com/repos/FragnetNetwork/hytale-query-a2s/releases/latest";
    private static final Pattern TAG_PATTERN = Pattern.compile("\"tag_name\"\\s*:\\s*\"v?([^\"]+)\"");

    private A2SQueryServer server;
    private String pluginVersion;

    public A2SQueryPlugin(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        pluginVersion = getManifest().getVersion().toString();

        int queryPort = determinePort();
        server = new A2SQueryServer(queryPort, getLogger());

        try {
            server.start();
            getLogger().at(Level.INFO).log("A2S query protocol active on UDP port %d", queryPort);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            getLogger().at(Level.SEVERE).log("A2S server startup interrupted");
            return;
        }

        Thread.startVirtualThread(this::checkLatestRelease);
    }

    @Override
    protected void shutdown() {
        if (server != null) {
            server.stop();
        }
    }

    private int determinePort() {
        String portEnv = System.getenv("QUERY_PORT");
        if (portEnv != null && !portEnv.isBlank()) {
            try {
                return Integer.parseInt(portEnv.trim());
            } catch (NumberFormatException ignored) {
                getLogger().at(Level.WARNING).log("QUERY_PORT invalid: '%s', using default", portEnv);
            }
        }
        return Options.getOptionSet().valuesOf(Options.BIND).getFirst().getPort() + 1;
    }

    private void checkLatestRelease() {
        try {
            Thread.sleep(Duration.ofSeconds(30));

            var client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

            var request = HttpRequest.newBuilder()
                    .uri(URI.create(RELEASES_API))
                    .header("Accept", "application/vnd.github+json")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return;

            Matcher m = TAG_PATTERN.matcher(response.body());
            if (m.find()) {
                String latest = m.group(1);
                if (!latest.equals(pluginVersion)) {
                    getLogger().at(Level.INFO).log("New version available: %s (installed: %s)", latest, pluginVersion);
                    getLogger().at(Level.INFO).log("https://github.com/FragnetNetwork/hytale-query-a2s/releases");
                }
            }
        } catch (Exception ignored) {
        }
    }
}
