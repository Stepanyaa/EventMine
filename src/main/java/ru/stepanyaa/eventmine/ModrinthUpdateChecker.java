package ru.stepanyaa.eventmine;

import org.bukkit.entity.Player;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ModrinthUpdateChecker {
    private static final String API_URL = "https://api.modrinth.com/v2/project/eventmine/version";
    private static final String PROJECT_URL = "https://modrinth.com/plugin/eventmine/versions";
    private static final Pattern VERSION_PATTERN = Pattern.compile("\\\"version_number\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"");
    private final EventMinePlugin plugin;

    public ModrinthUpdateChecker(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    public void check() {
        if (!plugin.getConfig().getBoolean("updates.enabled", true)) {
            return;
        }
        final boolean notifyAdmins = plugin.getConfig().getBoolean("updates.notify-admins", true);
        Thread worker = new Thread(() -> checkRemote(notifyAdmins), "EventMine-Modrinth-Update-Check");
        worker.setDaemon(true);
        worker.start();
    }

    private void checkRemote(boolean notifyAdmins) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(API_URL).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(7000);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "Stepanyaa/EventMine/2.0.0 (" + PROJECT_URL + ")");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                plugin.getLogger().fine("Modrinth update check returned HTTP " + status + ".");
                return;
            }
            String json = readAll(connection.getInputStream());
            String latest = findLatestVersion(json);
            if (latest == null) {
                plugin.getLogger().fine("Modrinth did not return a published EventMine version.");
                return;
            }
            if (compareVersions(latest, plugin.getDescription().getVersion()) > 0) {
                plugin.getLogger().info("A new EventMine version is available: " + latest + ". Download: " + PROJECT_URL);
                notifyAdmins(latest, notifyAdmins);
            } else {
                plugin.getLogger().fine("EventMine is up to date (" + latest + ").");
            }
        } catch (Exception exception) {
            plugin.getLogger().fine("Could not check EventMine updates on Modrinth: " + exception.getMessage());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private String readAll(InputStream input) throws Exception {
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                result.append(line);
            }
        }
        return result.toString();
    }

    private String findLatestVersion(String json) {
        Matcher matcher = VERSION_PATTERN.matcher(json);
        String latest = null;
        while (matcher.find()) {
            String candidate = matcher.group(1);
            if (latest == null || compareVersions(candidate, latest) > 0) {
                latest = candidate;
            }
        }
        return latest;
    }

    private int compareVersions(String left, String right) {
        int[] a = versionParts(left);
        int[] b = versionParts(right);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int av = i < a.length ? a[i] : 0;
            int bv = i < b.length ? b[i] : 0;
            if (av != bv) {
                return Integer.compare(av, bv);
            }
        }
        return 0;
    }

    private int[] versionParts(String value) {
        String normalized = value == null ? "" : value.trim().replaceFirst("^[vV]", "");
        String[] tokens = normalized.split("[.+-]", 4);
        int[] parts = new int[Math.min(tokens.length, 3)];
        for (int i = 0; i < parts.length; i++) {
            String digits = tokens[i].replaceAll("[^0-9].*$", "");
            try {
                parts[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
            } catch (NumberFormatException exception) {
                plugin.getLogger().fine("Could not parse version segment in '" + value + "': " + exception.getMessage());
                parts[i] = 0;
            }
        }
        return parts;
    }

    private void notifyAdmins(final String version, boolean enabled) {
        if (!enabled) {
            return;
        }
        plugin.getPlatform().executeGlobal(() -> {
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> {
                    if (!player.hasPermission("eventmine.admin")) {
                        return;
                    }
                    Map<String, String> placeholders = new HashMap<>();
                    placeholders.put("version", version);
                    placeholders.put("url", PROJECT_URL);
                    plugin.getMessages().send(player, "update-available", placeholders);
                });
            }
        });
    }
}
