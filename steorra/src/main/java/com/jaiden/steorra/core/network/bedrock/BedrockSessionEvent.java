package com.jaiden.steorra.core.network.bedrock;

import com.jaiden.steorra.api.event.Event;

import java.util.UUID;

public final class BedrockSessionEvent extends Event {
    public enum Stage { PACKS, QUEUED, ADMITTED, PLAYING, CLOSED }

    private final UUID playerId;
    private final String transport;
    private final Stage stage;
    private final int queuePosition;

    BedrockSessionEvent(UUID playerId, String transport, Stage stage, int queuePosition) {
        this.playerId = playerId;
        this.transport = transport;
        this.stage = stage;
        this.queuePosition = queuePosition;
    }

    public UUID playerId() { return playerId; }
    public String transport() { return transport; }
    public Stage stage() { return stage; }
    public int queuePosition() { return queuePosition; }
}
