package com.jaiden.steorra.core.player;

public record PlayerHunger(int food, float saturation, float exhaustion) implements com.jaiden.steorra.core.network.bedrock.packet.PlayerAttributesPacket.Hunger {
    public static final int MAX_FOOD = 20;
    public static final PlayerHunger FULL = new PlayerHunger(MAX_FOOD, 5, 0);

    public PlayerHunger {
        if (food < 0 || food > MAX_FOOD || !Float.isFinite(saturation) || !Float.isFinite(exhaustion)
                || saturation < 0 || saturation > food || exhaustion < 0 || exhaustion >= 4) {
            throw new IllegalArgumentException("Invalid player hunger");
        }
    }

    PlayerHunger eat(int nutrition, float restoredSaturation) {
        int fed = Math.min(MAX_FOOD, food + nutrition);
        return new PlayerHunger(fed, Math.min(fed, saturation + restoredSaturation), exhaustion);
    }

    PlayerHunger exert(float amount) {
        float tired = exhaustion + amount;
        int cost = (int) (tired / 4);
        int spentOnSaturation = Math.min(cost, (int) Math.ceil(saturation));
        return new PlayerHunger(Math.max(0, food - (cost - spentOnSaturation)),
                Math.max(0, saturation - spentOnSaturation), tired % 4);
    }
}
