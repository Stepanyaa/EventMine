package ru.stepanyaa.eventmine.eventapi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class EventRegistry {
    private final Map<String, EventMineEvent> events = new LinkedHashMap<>();

    public synchronized void register(EventMineEvent event) {
        if (event == null) throw new IllegalArgumentException("Event cannot be null");
        String id = normalize(event.getId());
        if (id.isEmpty()) throw new IllegalArgumentException("Event id cannot be empty");
        if (events.containsKey(id)) throw new IllegalStateException("Event is already registered: " + id);
        events.put(id, event);
    }

    public synchronized EventMineEvent get(String id) {
        return events.get(normalize(id));
    }

    public synchronized Collection<EventMineEvent> getEvents() {
        return Collections.unmodifiableList(new ArrayList<>(events.values()));
    }

    private String normalize(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }
}
