package com.jaiden.steorra.api.event;

import java.util.UUID;

/**
 * Decoded client packet before gameplay dispatch, on the session event loop.
 * Only initialized players are included. Listeners must not block.
 * payloadBytes excludes the packet header.
 * Cancellation is restricted to chat, emotes and level sounds.
 */
public final class DataPacketReceiveEvent extends Event {
    private final UUID playerId;
    private final int packetId;
    private final int payloadBytes;
    private final boolean cancellable;

    public DataPacketReceiveEvent(UUID playerId, int packetId, int payloadBytes, boolean cancellable) {
        this.playerId = playerId;
        this.packetId = packetId;
        this.payloadBytes = payloadBytes;
        this.cancellable = cancellable;
    }

    public UUID playerId() { return playerId; }
    public int packetId() { return packetId; }
    public int payloadBytes() { return payloadBytes; }
    public boolean cancellable() { return cancellable; }
    @Override public void setCancelled(boolean cancel) { super.setCancelled(cancellable && cancel); }
}
