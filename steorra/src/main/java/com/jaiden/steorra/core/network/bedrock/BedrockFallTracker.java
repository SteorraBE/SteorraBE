package com.jaiden.steorra.core.network.bedrock;

final class BedrockFallTracker {
    private static final float SAFE_FALL_DISTANCE = 3.0F;
    private static final float LANDING_TOLERANCE = 0.03F;
    private float peakY = Float.NaN;

    boolean tracking() { return !Float.isNaN(peakY); }

    int accept(float previousY, float y, boolean grounded) {
        if (!grounded) {
            peakY = tracking() ? Math.max(peakY, y) : Math.max(previousY, y);
            return 0;
        }
        float distance = (tracking() ? peakY : previousY) - y;
        reset();
        return Math.max(0, (int) Math.ceil(distance - SAFE_FALL_DISTANCE - LANDING_TOLERANCE));
    }

    void reset() { peakY = Float.NaN; }
}
