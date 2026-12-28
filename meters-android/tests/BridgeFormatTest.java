package org.miatoff.metersbox;

/**
 * TPMS bridge /live.txt formatting tests (bar, not psi).
 * Run: javac -d /tmp/bridgetest src/org/miatoff/metersbox/TpmsBridge.java tests/BridgeFormatTest.java
 *      java -cp /tmp/bridgetest org.miatoff.metersbox.BridgeFormatTest
 */
public class BridgeFormatTest {
    private static int checks = 0;

    private static void eq(String what, String got, String want) {
        checks++;
        if (!got.equals(want)) {
            throw new AssertionError(what + ": got <" + got + "> want <" + want + ">");
        }
    }

    private static void isTrue(String what, boolean cond) {
        checks++;
        if (!cond) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        // raw 172 -> 172*0.01373 = 2.362 bar (~34.3 psi after CMU conversion)
        double[] p = {172 * 0.01373, 170 * 0.01373, 0, 0};
        boolean[] haveP = {true, true, false, false};
        double[] t = {24, 0, 0, 25};
        boolean[] haveT = {true, false, false, true};
        String body = TpmsBridge.formatLiveText(p, haveP, t, haveT, 7);
        eq("body", body, "TireP1=2.362\nTireT1=24\nTireP2=2.334\nTireT4=25\n"
                + "racebox_connected=0\nracebox_age_ms=-1\nLiveSeq=7\n");
        isTrue("LiveSeq last with newline", body.endsWith("LiveSeq=7\n"));
        isTrue("bar not psi", !body.contains("34."));

        // No data yet: only LiveSeq, collector's Tire filter finds nothing.
        String empty = TpmsBridge.formatLiveText(
                new double[4], new boolean[4], new double[4], new boolean[4], 0);
        eq("empty", empty, "racebox_connected=0\nracebox_age_ms=-1\nLiveSeq=0\n");

        // Every line matches the CMU collector awk pattern.
        for (String line : body.split("\n")) {
            isTrue("line pattern " + line,
                    line.matches("Tire[PT][1-4]=-?[0-9]+(\\.[0-9]+)?")
                            || line.matches("racebox_(connected|age_ms)=-?[0-9]+")
                            || line.matches("LiveSeq=[0-9]+"));
        }
        System.out.println("BridgeFormatTest: " + checks + " checks OK");
    }
}
