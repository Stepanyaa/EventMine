package ru.stepanyaa.eventmine.season;

import java.util.Locale;

public enum Season {
    WINTER("winter", "Winter"),
    SPRING("spring", "Spring"),
    SUMMER("summer", "Summer"),
    AUTUMN("autumn", "Autumn");

    private final String id;
    private final String defaultName;

    Season(String id, String defaultName) {
        this.id = id;
        this.defaultName = defaultName;
    }

    public String getId() {
        return id;
    }

    public String getDefaultName() {
        return defaultName;
    }

    public static Season fromId(String value) {
        if (value == null) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (Season season : values()) {
            if (season.id.equals(normalized) || season.name().equalsIgnoreCase(normalized)) return season;
        }
        return null;
    }
}
