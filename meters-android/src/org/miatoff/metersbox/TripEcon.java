package org.miatoff.metersbox;

/**
 * Trip distance and average fuel economy, computed in the app because the
 * CMU channels they replace (PID_Drv1Dstnc_curr, Drv1AvlFuelE in
 * meters/js/data.js) are smdb fields with no CAN ID in the DBC or repo.
 *
 * Trip integrates vehicle speed (trapezoidal between samples). Gaps longer
 * than MAX_SPEED_GAP_MS are not integrated: the diagnostic phase between
 * CAN monitor bursts is ~0.5-1 s, so 5 s covers it, while a disconnect or
 * the app being away does not invent distance.
 *
 * Fuel used integrates an instantaneous fuel rate (L/h): OBD PID 015E when
 * the car supports it, else estimated from MAF (0110) assuming stoichiometric
 * AFR 14.7 and petrol density 0.745 kg/L. That estimate is rough under
 * enrichment / fuel cut, so econ is an approximation of the CMU average,
 * not the same number. Average econ = fuel used / trip distance, in
 * canonical L/100km (the UI converts to km/L when the profile asks).
 *
 * Pure math, no Android types, so tests/TripEconTest.java can run it on a PC.
 * The caller persists tripKm()/fuelUsedL() (SharedPreferences) and restores
 * them through the constructor.
 */
final class TripEcon {
    static final long MAX_SPEED_GAP_MS = 5000;
    static final long MAX_FUEL_GAP_MS = 15000; // diagnostic samples are ~5 s apart in CAN mode
    static final double MIN_TRIP_FOR_ECON_KM = 0.1;

    private double tripKm;
    private double fuelUsedL;
    private double lastSpeedKmh = -1;
    private long lastSpeedAtMs = -1;
    private double lastFuelRateLph = -1;
    private long lastFuelAtMs = -1;

    TripEcon(double tripKm, double fuelUsedL) {
        this.tripKm = Math.max(0, tripKm);
        this.fuelUsedL = Math.max(0, fuelUsedL);
    }

    synchronized void reset() {
        tripKm = 0;
        fuelUsedL = 0;
        // Keep last speed/rate so integration continues seamlessly.
    }

    synchronized void onSpeed(double kmh, long nowMs) {
        if (kmh < 0 || kmh > 300) return;
        if (lastSpeedAtMs >= 0) {
            long dt = nowMs - lastSpeedAtMs;
            if (dt > 0 && dt <= MAX_SPEED_GAP_MS) {
                tripKm += (lastSpeedKmh + kmh) / 2.0 * dt / 3600000.0;
            }
        }
        lastSpeedKmh = kmh;
        lastSpeedAtMs = nowMs;
    }

    synchronized void onFuelRate(double litresPerHour, long nowMs) {
        if (litresPerHour < 0 || litresPerHour > 100) return;
        if (lastFuelAtMs >= 0) {
            long dt = nowMs - lastFuelAtMs;
            if (dt > 0 && dt <= MAX_FUEL_GAP_MS) {
                // Hold the previous rate over the interval (samples are sparse).
                fuelUsedL += lastFuelRateLph * dt / 3600000.0;
            }
        }
        lastFuelRateLph = litresPerHour;
        lastFuelAtMs = nowMs;
    }

    /** MAF g/s -> fuel L/h at AFR 14.7, petrol 0.745 kg/L. */
    static double mafToLitresPerHour(double mafGramsPerSec) {
        return mafGramsPerSec / 14.7 * 3600.0 / 745.0;
    }

    synchronized double tripKm() { return tripKm; }
    synchronized double fuelUsedL() { return fuelUsedL; }

    /** Average L/100km since reset, or NaN until there is enough trip/fuel. */
    synchronized double econLPer100km() {
        if (tripKm < MIN_TRIP_FOR_ECON_KM || fuelUsedL <= 0) return Double.NaN;
        return fuelUsedL / tripKm * 100.0;
    }
}
