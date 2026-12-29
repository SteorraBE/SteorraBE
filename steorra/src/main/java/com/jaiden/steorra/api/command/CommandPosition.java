package com.jaiden.steorra.api.command;

public record CommandPosition(float x, float y, float z) {
    public CommandPosition {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z))
            throw new IllegalArgumentException("Coordinates must be finite.");
    }

    public static float value(String token, float base) {
        boolean relative = token.startsWith("~");
        String number = relative ? token.substring(1) : token;
        float value = relative && number.isEmpty() ? 0 : Float.parseFloat(number);
        if (relative) value += base;
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Invalid coordinate or rotation.");
        return value;
    }

    private static float axis(String token, float base, boolean center) {
        float result = value(token, base);
        return center && token.matches("[+-]?[0-9]+") ? result + 0.5F : result;
    }

    public CommandPosition resolve(String position, float yaw, float pitch) {
        var parts = position.split(" ");
        if (parts.length != 3) throw new IllegalArgumentException("Expected three coordinates.");
        if (!parts[0].startsWith("^"))
            return new CommandPosition(axis(parts[0], x, true), axis(parts[1], y, false), axis(parts[2], z, true));
        float[] local = new float[3];
        for (int i = 0; i < 3; i++) {
            if (!parts[i].startsWith("^")) throw new IllegalArgumentException("Use ^ for all three local coordinates.");
            local[i] = parts[i].length() == 1 ? 0 : Float.parseFloat(parts[i].substring(1));
        }
        double h = Math.toRadians(yaw), v = Math.toRadians(pitch);
        double forward = local[1] * Math.sin(v) + local[2] * Math.cos(v);
        return new CommandPosition((float) (x + local[0] * Math.cos(h) - forward * Math.sin(h)),
                (float) (y + local[1] * Math.cos(v) - local[2] * Math.sin(v)),
                (float) (z + local[0] * Math.sin(h) + forward * Math.cos(h)));
    }
}
