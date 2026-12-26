package org.miatoff.metersbox;

/**
 * Fuel-level display smoothing (v2.1): the raw CAN/OBD level sloshes
 * around by several percent while driving, so the gauge only gets a
 * new value every {@link #PUBLISH_MS} - the average of the samples
 * seen since the last publish. The first sample publishes at once so
 * the tile is never blank, and a big sustained jump (refuel) publishes
 * early instead of waiting out the interval.
 */
final class FuelLevel {
    static final long PUBLISH_MS = 5 * 60 * 1000L;
    static final long EARLY_MS = 60 * 1000L;
    static final double EARLY_JUMP = 8.0; // percentage points

    private double published = Double.NaN;
    private long publishedAt = -1;
    private double sum = 0;
    private int count = 0;

    /** Returns the value to display, or NaN to keep the previous one. */
    synchronized double sample(double percent, long nowMs) {
        if (Double.isNaN(percent) || percent < 0 || percent > 100) return Double.NaN;
        sum += percent;
        count++;
        double avg = sum / count;
        if (Double.isNaN(published)) return publish(avg, nowMs);
        long since = nowMs - publishedAt;
        if (since >= PUBLISH_MS) return publish(avg, nowMs);
        if (since >= EARLY_MS && Math.abs(avg - published) >= EARLY_JUMP) {
            return publish(avg, nowMs);
        }
        return Double.NaN;
    }

    private double publish(double avg, long nowMs) {
        published = avg;
        publishedAt = nowMs;
        sum = 0;
        count = 0;
        return avg;
    }
}
