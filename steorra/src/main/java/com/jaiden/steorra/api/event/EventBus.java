package com.jaiden.steorra.api.event;

import com.jaiden.steorra.core.TimingsProfiler;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class EventBus {
    private final Map<Class<? extends Event>, CopyOnWriteArrayList<EventListener<?>>> listeners =
            new ConcurrentHashMap<>();

    public boolean hasListeners(Class<? extends Event> eventType) {
        var registered = listeners.get(eventType);
        return registered != null && !registered.isEmpty();
    }

    public <T extends Event> void register(Class<T> eventType, EventListener<T> listener) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(listener, "listener");
        listeners.computeIfAbsent(eventType, key -> new CopyOnWriteArrayList<>()).addIfAbsent(listener);
    }

    public <T extends Event> boolean unregister(Class<T> eventType, EventListener<T> listener) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(listener, "listener");
        CopyOnWriteArrayList<EventListener<?>> registered = listeners.get(eventType);
        if (registered == null) return false;
        boolean removed = registered.remove(listener);
        if (registered.isEmpty()) listeners.remove(eventType, registered);
        return removed;
    }

    @SuppressWarnings("unchecked")
    public <T extends Event> void call(T event) {
        Objects.requireNonNull(event, "event");
        List<EventListener<?>> list = listeners.get(event.getClass());
        if (list == null) return;

        String eventSection = event.getClass().getSimpleName();
        TimingsProfiler.startSection(eventSection);
        try {
            for (EventListener<?> listener : list) {
                String listenerSection = listener.getClass().getSimpleName();
                boolean previouslyCancelled = event.isCancelled();
                TimingsProfiler.startSection(listenerSection);
                try {
                    ((EventListener<T>) listener).onEvent(event);
                } catch (RuntimeException | LinkageError exception) {
                    event.setCancelled(true);
                    System.out.println("[EventBus] ERROR in " + listenerSection + " for "
                            + eventSection + ": " + exception.getMessage());
                } finally {
                    if (previouslyCancelled) event.setCancelled(true);
                    TimingsProfiler.endSection(listenerSection);
                }
            }
        } finally {
            TimingsProfiler.endSection(eventSection);
        }
    }

    public void fireTickEvent() {
        call(new TickEvent());
    }

    public void clear() {
        listeners.clear();
    }
}
