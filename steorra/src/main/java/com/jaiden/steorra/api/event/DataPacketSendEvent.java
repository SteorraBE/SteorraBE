package com.jaiden.steorra.api.event;

import java.util.UUID;

/**
 * Server packet before transport encryption, on the session event loop.
 * Only initialized players are included. Listeners must not block.
 * batchBytes includes compression framing.
 * Cancellation is restricted to chat, emotes and level sounds.
 */
public final class DataPacketSendEvent extends Event {
    private final UUID playerId;
    private final int packetId;
    private final int batchBytes;
    private final boolean cancellable;

    public DataPacketSendEvent(UUID playerId, int packetId, int batchBytes, boolean cancellable) {
        this.playerId = playerId;
        this.packetId = packetId;
        this.batchBytes = batchBytes;
        this.cancellable = cancellable;
    }

    public UUID playerId() { return playerId; }
    public int packetId() { return packetId; }
    public int batchBytes() { return batchBytes; }
    public boolean cancellable() { return cancellable; }
    @Override public void setCancelled(boolean cancel) { super.setCancelled(cancellable && cancel); }
}
