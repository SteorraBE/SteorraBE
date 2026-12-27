package com.jaiden.steorra.core.player;

public record PlayerExperience(long points) {
    public static final int MAX_LEVEL = 24_791;
    private static final long MAX_POINTS = pointsAtLevel(MAX_LEVEL);
    public static final PlayerExperience EMPTY = new PlayerExperience(0);

    public PlayerExperience {
        if (points < 0 || points > MAX_POINTS) throw new IllegalArgumentException("Invalid experience points");
    }

    public PlayerExperience add(int amount) {
        if (amount < 0) throw new IllegalArgumentException("Experience earned cannot be negative");
        long next = Math.min(points + amount, MAX_POINTS);
        return next == points ? this : new PlayerExperience(next);
    }

    public PlayerExperience spendLevels(int amount) {
        int current = level();
        if (amount < 0 || amount > current) throw new IllegalArgumentException("Insufficient experience levels");
        if (amount == 0) return this;
        int next = current - amount;
        long start = pointsAtLevel(next);
        long fraction = (points - pointsAtLevel(current)) * (pointsAtLevel(next + 1) - start)
                / (pointsAtLevel(current + 1) - pointsAtLevel(current));
        return new PlayerExperience(start + fraction);
    }

    public int level() {
        int low = 0;
        int high = MAX_LEVEL;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            if (pointsAtLevel(middle) <= points) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    public float progress() {
        int level = level();
        long start = pointsAtLevel(level);
        return (float) (points - start) / (pointsAtLevel(level + 1) - start);
    }

    private static long pointsAtLevel(long level) {
        if (level <= 15) return level * (level + 6);
        if (level <= 30) {
            long steps = level - 15;
            return 315 + steps * (74 + 5 * (steps - 1)) / 2;
        }
        long steps = level - 30;
        return 1395 + steps * (224 + 9 * (steps - 1)) / 2;
    }
}
