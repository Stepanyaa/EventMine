package ru.stepanyaa.eventmine.eventapi;

public interface EventMineEvent {
    String getId();
    String getDisplayName();
    boolean isActive();
    boolean isBusy();
    boolean isEnabled();
    void startAutomatically();
}
