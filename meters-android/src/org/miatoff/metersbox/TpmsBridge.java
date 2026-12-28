package org.miatoff.metersbox;

import java.util.Locale;
import java.util.Map;

/** TPMS bridge /live.txt formatting (pure, unit-testable). */
final class TpmsBridge {
    private TpmsBridge() { }

    /**
     * Body for the CMU collector: TireP1-4 in bar (raw * 0.01373, the
     * Meters channel's canonical unit - bridge v1.3 served psi and the CMU
     * built-in TIRES page multiplied by 14.5038 again, ~493 psi bug),
     * TireT1-4 in degC, LiveSeq as the last line.
     */
    static String formatLiveText(double[] pBar, boolean[] haveP,
                                 double[] tDegC, boolean[] haveT, long seq) {
        return formatLiveText(pBar, haveP, tDegC, haveT, seq, null, false, -1);
    }

    /**
     * Same body plus RaceBox Mini GPS fields (v2.2) before LiveSeq, so the
     * existing Tire lines and LiveSeq-last shape are unchanged. gps_* lines
     * appear only once a sample exists; racebox_connected/age always appear
     * in this form. Age is ms since the last sample (-1 = never). The
     * packet carries PDOP (not HDOP), served as gps_pdop.
     */
    static String formatLiveText(double[] pBar, boolean[] haveP,
                                 double[] tDegC, boolean[] haveT, long seq,
                                 RaceBoxParser.Sample gps, boolean raceboxConnected,
                                 long raceboxAgeMs) {
        return formatLiveText(pBar, haveP, tDegC, haveT, seq, gps,
                raceboxConnected, raceboxAgeMs, null);
    }

    /**
     * OBD/CAN channels served as obd_* lines (v3.1.0, for the WebSocket
     * push and equally on HTTP live.txt): {channel key in the collector's
     * latest-values map, line name, format}. Only channels seen so far
     * appear. Existing Tire/gps/racebox lines and LiveSeq-last are
     * unchanged, so older parsers keep working.
     */
    private static final String[][] OBD_FIELDS = {
            {"rpm", "obd_rpm", "%.1f"},
            {"speed", "obd_speed_kmh", "%.2f"},
            {"throttle", "obd_throttle_pct", "%.1f"},
            {"gear", "obd_gear", "%.0f"},
            {"clutch", "obd_clutch", "%.0f"},
            {"steer", "obd_steer_deg", "%.1f"},
            {"brake", "obd_brake_bar", "%.2f"},
            {"gLat", "obd_glat", "%.3f"},
            {"gLong", "obd_glong", "%.3f"},
            {"yaw", "obd_yaw_dps", "%.2f"},
            {"load", "obd_load_pct", "%.1f"},
            {"coolant", "obd_coolant_c", "%.0f"},
            {"iat", "obd_iat_c", "%.0f"},
            {"outside", "obd_outside_c", "%.1f"},
            {"fuel", "obd_fuel_pct", "%.1f"},
            {"trip", "obd_trip_km", "%.2f"},
            {"econ", "obd_econ_l100km", "%.2f"},
            {"voltage", "obd_voltage_v", "%.2f"},
    };

    static String formatLiveText(double[] pBar, boolean[] haveP,
                                 double[] tDegC, boolean[] haveT, long seq,
                                 RaceBoxParser.Sample gps, boolean raceboxConnected,
                                 long raceboxAgeMs, Map<String, Double> obd) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (haveP[i]) sb.append(String.format(Locale.US, "TireP%d=%.3f\n", i + 1, pBar[i]));
            if (haveT[i]) sb.append(String.format(Locale.US, "TireT%d=%.0f\n", i + 1, tDegC[i]));
        }
        if (gps != null) {
            if (gps.latLonValid && gps.fixStatus >= 2) {
                sb.append(String.format(Locale.US, "gps_lat=%.7f\n", gps.latDeg));
                sb.append(String.format(Locale.US, "gps_lon=%.7f\n", gps.lonDeg));
                sb.append(String.format(Locale.US, "gps_alt_m=%.1f\n", gps.altMslM));
            }
            sb.append(String.format(Locale.US, "gps_speed_kmh=%.2f\n", gps.speedKmh));
            if (gps.headingValid) {
                sb.append(String.format(Locale.US, "gps_heading=%.1f\n", gps.headingDeg));
            }
            sb.append("gps_fix=").append(gps.fixStatus).append('\n');
            sb.append("gps_sats=").append(gps.sats).append('\n');
            sb.append(String.format(Locale.US, "gps_pdop=%.2f\n", gps.pdop));
            sb.append(String.format(Locale.US, "gps_hacc_m=%.2f\n", gps.hAccM));
            sb.append(String.format(Locale.US, "racebox_gx=%.3f\n", gps.gX));
            sb.append(String.format(Locale.US, "racebox_gy=%.3f\n", gps.gY));
            sb.append(String.format(Locale.US, "racebox_gz=%.3f\n", gps.gZ));
            sb.append(String.format(Locale.US, "racebox_yaw_dps=%.2f\n", gps.rotZ));
            sb.append("racebox_battery=").append(gps.batteryPct).append('\n');
        }
        sb.append("racebox_connected=").append(raceboxConnected ? 1 : 0).append('\n');
        sb.append("racebox_age_ms=").append(raceboxAgeMs).append('\n');
        if (obd != null) {
            for (String[] field : OBD_FIELDS) {
                Double v = obd.get(field[0]);
                if (v == null || Double.isNaN(v) || Double.isInfinite(v)) continue;
                sb.append(String.format(Locale.US,
                        field[1] + "=" + field[2] + "\n", v));
            }
        }
        sb.append("LiveSeq=").append(seq).append('\n');
        return sb.toString();
    }
}
