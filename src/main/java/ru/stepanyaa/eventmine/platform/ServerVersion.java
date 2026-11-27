package ru.stepanyaa.eventmine.platform;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ServerVersion implements Comparable<ServerVersion> {
    private static final Pattern VERSION_PATTERN = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private final int major;
    private final int minor;
    private final int patch;

    private ServerVersion(int major, int minor, int patch) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
    }

    public static ServerVersion parse(String value) {
        Matcher matcher = VERSION_PATTERN.matcher(value == null ? "" : value);
        if (!matcher.find()) throw new IllegalArgumentException("Unsupported server version format: " + value);
        return new ServerVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3)));
    }

    public boolean isSupported() {
        ServerVersion minimum = new ServerVersion(1, 16, 5);
        ServerVersion maximum = new ServerVersion(26, 3, 0);
        return compareTo(minimum) >= 0 && compareTo(maximum) <= 0;
    }

    public String toString() {
        return patch == 0 ? major + "." + minor : major + "." + minor + "." + patch;
    }

    public int compareTo(ServerVersion other) {
        if (major != other.major) return Integer.compare(major, other.major);
        if (minor != other.minor) return Integer.compare(minor, other.minor);
        return Integer.compare(patch, other.patch);
    }
}
