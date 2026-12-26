package org.miatoff.metersbox;

/** Hand-computed checks for FuelLevel (5-min average) and GForce
 *  (stationary zero learning, stale-CAN fallbacks). */
public class FuelLevelGForceTest {
    private static int checks = 0;

    private static void eq(String what, double got, double want, double tol) {
        checks++;
        if (Double.isNaN(got) || Math.abs(got - want) > tol) {
            throw new AssertionError(what + ": got " + got + " want " + want);
        }
    }

    private static void isNaN(String what, double got) {
        checks++;
        if (!Double.isNaN(got)) throw new AssertionError(what + ": got " + got + " want NaN");
    }

    public static void main(String[] args) {
        // --- FuelLevel: first sample shows, then 5-min average ---
        FuelLevel f = new FuelLevel();
        eq("first fuel", f.sample(90, 0), 90, 1e-9);
        isNaN("slosh held", f.sample(84, 60_000));
        isNaN("slosh held 2", f.sample(96, 120_000));
        // At 5 min: average of 84, 96, 90 = 90 (samples since publish;
        // the first 90 was consumed by the first publish).
        eq("5-min average", f.sample(90, 300_000), 90, 1e-9);
        // Refuel jump publishes early after 60 s: avg of 100,100 = 100.
        isNaN("jump too soon", f.sample(100, 330_000));
        eq("refuel early", f.sample(100, 361_000), 100, 1e-9);
        isNaN("bad sample", f.sample(-1, 400_000));

        // --- GForce zero learning: stationary bias 0.11 is learned ---
        GForce g = new GForce();
        double v = 0;
        for (int i = 0; i < 200; i++) v = g.onCanLong(0.11, 0, i * 50L);
        eq("zero learned", v, 0, 0.005);
        // Once moving, offset no longer adapts: +0.41 raw -> +0.30 shown.
        eq("accel after learn", g.onCanLong(0.41, 50, 20_000), 0.30, 0.01);
        eq("still offset later", g.onCanLong(0.11, 0, 30_000), 0, 0.01);

        // Offset cap: a 1 G stationary bias only teaches 0.25.
        GForce g2 = new GForce();
        for (int i = 0; i < 500; i++) v = g2.onCanLat(1.0, 0, i * 50L);
        eq("offset capped", v, 0.75, 0.01);

        // --- Fallback gLong from speed derivative (CAN G never seen) ---
        GForce g3 = new GForce();
        isNaN("no derivative yet", g3.onSpeed(0, 0));
        // 0 -> 36 km/h in 2 s in 100 ms steps: a = 10/2/9.80665 = 0.51 G.
        for (int i = 1; i <= 20; i++) v = g3.onSpeed(36.0 * i / 20, i * 100L);
        eq("derivative gLong", v, 0.51, 0.05);
        // Fresh CAN G suppresses the fallback.
        g3.onCanLong(0.2, 36, 2100);
        isNaN("CAN fresh, no fallback", g3.onSpeed(38, 2200));
        // Stale CAN (>2 s) brings it back.
        v = g3.onSpeed(40, 5000);
        checks++;
        if (Double.isNaN(v)) throw new AssertionError("stale CAN fallback missing");

        // --- Fallback gLat from speed x yaw ---
        GForce g4 = new GForce();
        // 36 km/h = 10 m/s, yaw 28.1 deg/s = 0.49 rad/s -> 0.5 G.
        eq("yaw gLat", g4.onYaw(28.1, 36, 0), 0.5, 0.02);
        g4.onCanLat(0.1, 36, 100);
        isNaN("CAN lat fresh", g4.onYaw(28.1, 36, 200));

        System.out.println("FuelLevelGForceTest: " + checks + " checks OK");
    }
}
