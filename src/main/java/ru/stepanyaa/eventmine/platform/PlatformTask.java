package ru.stepanyaa.eventmine.platform;

public interface PlatformTask {
    void cancel();
    boolean isCancelled();
}
