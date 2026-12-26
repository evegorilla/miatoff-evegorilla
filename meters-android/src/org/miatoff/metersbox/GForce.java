package org.miatoff.metersbox;

/**
 * G-force conditioning (v2.1). Real-car test 2026-12-26: the 2077
 * G-FORCE page sat at ~0.11 G and barely reacted. Two defences:
 *
 * 1. Zero-offset learning: while the car is still stationary (before
 *    it first moves this session) the CAN gLat/gLong readings are
 *    averaged into an offset that is subtracted afterwards, so sensor
 *    bias / a slightly tilted park does not pin the dot off-centre.
 *    The offset is capped so a slope cannot teach a wild zero.
 * 2. Fallbacks if the CAN G frames go stale (or never arrive): gLong
 *    from the speed derivative and gLat from speed x yaw rate, so the
 *    page always responds to driving.
 */
final class GForce {
    static final long STALE_MS = 2000;
    private static final double MAX_OFFSET = 0.25;
    private static final double LEARN_ALPHA = 0.08;

    private double offsetLat = 0, offsetLong = 0;
    private boolean moved = false;
    private long lastCanLatAt = -1, lastCanLongAt = -1;
    private double lastLat = Double.NaN, lastLong = Double.NaN;

    private double prevSpeedKmh = -1;
    private long prevSpeedAt = -1;
    private double derivLong = 0;
    private boolean haveDeriv = false;
    private double yawDegS = Double.NaN;
    private long yawAt = -1;

    /** Corrected lateral G for a raw CAN reading. */
    synchronized double onCanLat(double raw, double speedKmh, long nowMs) {
        noteSpeed(speedKmh);
        if (!moved && speedKmh >= 0 && speedKmh < 1) {
            offsetLat = clamp(offsetLat + (raw - offsetLat) * LEARN_ALPHA);
        }
        lastCanLatAt = nowMs;
        lastLat = raw - offsetLat;
        return lastLat;
    }

    /** Corrected longitudinal G for a raw CAN reading. */
    synchronized double onCanLong(double raw, double speedKmh, long nowMs) {
        noteSpeed(speedKmh);
        if (!moved && speedKmh >= 0 && speedKmh < 1) {
            offsetLong = clamp(offsetLong + (raw - offsetLong) * LEARN_ALPHA);
        }
        lastCanLongAt = nowMs;
        lastLong = raw - offsetLong;
        return lastLong;
    }

    private void noteSpeed(double speedKmh) {
        if (speedKmh > 5) moved = true;
    }

    private static double clamp(double v) {
        return Math.max(-MAX_OFFSET, Math.min(MAX_OFFSET, v));
    }

    /** Feeds the speed derivative and returns a fallback gLong, or NaN
     *  while the CAN value is fresh (or no derivative exists yet). */
    synchronized double onSpeed(double kmh, long nowMs) {
        noteSpeed(kmh);
        if (prevSpeedKmh >= 0) {
            long dt = nowMs - prevSpeedAt;
            if (dt >= 80 && dt <= 1000) {
                double a = (kmh - prevSpeedKmh) / 3.6 / (dt / 1000.0) / 9.80665;
                a = Math.max(-1.2, Math.min(1.2, a));
                derivLong = haveDeriv ? derivLong + (a - derivLong) * 0.35 : a;
                haveDeriv = true;
            }
        }
        prevSpeedKmh = kmh;
        prevSpeedAt = nowMs;
        if (haveDeriv && (lastCanLongAt < 0 || nowMs - lastCanLongAt > STALE_MS)) {
            lastLong = derivLong;
            return derivLong;
        }
        return Double.NaN;
    }

    /** Records yaw; returns a fallback gLat (v * yaw), or NaN while the
     *  CAN value is fresh. Sign: yaw positive = turning right (Meters
     *  convention), so the product is the felt lateral G sign the page
     *  expects for gLat. */
    synchronized double onYaw(double degPerSec, double speedKmh, long nowMs) {
        yawDegS = degPerSec;
        yawAt = nowMs;
        if (speedKmh >= 0 && (lastCanLatAt < 0 || nowMs - lastCanLatAt > STALE_MS)) {
            double lat = (speedKmh / 3.6) * Math.toRadians(degPerSec) / 9.80665;
            lastLat = Math.max(-1.5, Math.min(1.5, lat));
            return lastLat;
        }
        return Double.NaN;
    }

    synchronized double lastLat() { return lastLat; }
    synchronized double lastLong() { return lastLong; }
}
