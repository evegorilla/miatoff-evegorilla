package org.miatoff.metersbox;

import java.util.Locale;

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
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (haveP[i]) sb.append(String.format(Locale.US, "TireP%d=%.3f\n", i + 1, pBar[i]));
            if (haveT[i]) sb.append(String.format(Locale.US, "TireT%d=%.0f\n", i + 1, tDegC[i]));
        }
        sb.append("LiveSeq=").append(seq).append('\n');
        return sb.toString();
    }
}
