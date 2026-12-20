package org.miatoff.metersbox;

/**
 * Trip/econ math tests.
 * Run: javac -d /tmp/triptest src/org/miatoff/metersbox/TripEcon.java tests/TripEconTest.java
 *      java -cp /tmp/triptest org.miatoff.metersbox.TripEconTest
 */
public class TripEconTest {
    private static int checks = 0;

    private static void eq(String what, double got, double want, double tol) {
        checks++;
        if (Math.abs(got - want) > tol) {
            throw new AssertionError(what + ": got " + got + " want " + want);
        }
    }

    private static void isTrue(String what, boolean cond) {
        checks++;
        if (!cond) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        // 60 km/h for 60 s in 1 s samples = 1.0 km.
        TripEcon t = new TripEcon(0, 0);
        for (int s = 0; s <= 60; s++) t.onSpeed(60, s * 1000L);
        eq("60km/h 60s", t.tripKm(), 1.0, 1e-9);

        // Gap handling: a 10 s sample gap must not invent distance.
        TripEcon t2 = new TripEcon(0, 0);
        t2.onSpeed(0, 0);
        t2.onSpeed(60, 10000); // gap > MAX? 10 s > 5 s: must NOT integrate
        eq("long gap skipped", t2.tripKm(), 0, 1e-9);
        t2.onSpeed(60, 15000); // 5 s at 60 = 1/12 km
        eq("5s gap integrated", t2.tripKm(), 60.0 * 5 / 3600, 1e-9);

        // Restored state continues from saved values.
        TripEcon t3 = new TripEcon(128.4, 8.0);
        eq("restored trip", t3.tripKm(), 128.4, 1e-9);
        eq("restored econ", t3.econLPer100km(), 8.0 / 128.4 * 100, 1e-9);

        // Fuel: 6 L/h held over two 5 s diagnostic intervals = 6*10/3600 L.
        TripEcon t4 = new TripEcon(0, 0);
        t4.onFuelRate(6, 0);
        t4.onFuelRate(6, 5000);
        t4.onFuelRate(6, 10000);
        eq("fuel integral", t4.fuelUsedL(), 6.0 * 10 / 3600, 1e-9);
        // 20 s gap: not integrated.
        t4.onFuelRate(6, 30000);
        eq("fuel long gap skipped", t4.fuelUsedL(), 6.0 * 10 / 3600, 1e-9);

        // Econ: 1 km using 0.08 L = 8 L/100km; NaN before enough trip.
        TripEcon t5 = new TripEcon(0, 0);
        isTrue("econ NaN at start", Double.isNaN(t5.econLPer100km()));
        for (int s = 0; s <= 60; s++) t5.onSpeed(60, s * 1000L); // 1 km
        t5.onFuelRate(4.8, 0);
        t5.onFuelRate(4.8, 15000);
        t5.onFuelRate(4.8, 30000);
        t5.onFuelRate(4.8, 45000);
        t5.onFuelRate(4.8, 60000); // 4.8 L/h * 60 s = 0.08 L
        eq("econ 8 L/100km", t5.econLPer100km(), 8.0, 1e-9);

        // MAF estimate: 14.7 g/s air -> 1 g/s fuel -> 3600/745 L/h.
        eq("maf conversion", TripEcon.mafToLitresPerHour(14.7), 3600.0 / 745.0, 1e-9);

        // Reset zeroes trip/fuel but integration continues.
        t5.reset();
        eq("reset trip", t5.tripKm(), 0, 1e-9);
        isTrue("reset econ NaN", Double.isNaN(t5.econLPer100km()));
        t5.onSpeed(60, 61000);
        eq("post-reset integration", t5.tripKm(), 60.0 / 3600, 1e-9);

        // Implausible samples ignored.
        TripEcon t6 = new TripEcon(0, 0);
        t6.onSpeed(999, 0);
        t6.onSpeed(60, 1000);
        eq("bad speed ignored", t6.tripKm(), 0, 1e-9);
        t6.onFuelRate(-1, 0);
        t6.onFuelRate(6, 5000);
        eq("bad fuel rate ignored", t6.fuelUsedL(), 0, 1e-9);

        System.out.println("TripEconTest: " + checks + " checks passed");
    }
}
