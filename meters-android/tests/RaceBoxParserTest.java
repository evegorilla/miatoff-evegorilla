package org.miatoff.metersbox;

import java.util.List;

/**
 * RaceBox data-message parser tests. The example packet is the one from
 * RaceBox BLE Protocol Documentation Revision 9 (example packet from
 * RaceBox Mini / Mini S, with its published decoding).
 * Run: javac -d /tmp/rbtest src/org/miatoff/metersbox/RaceBoxParser.java \
 *        src/org/miatoff/metersbox/TpmsBridge.java tests/RaceBoxParserTest.java
 *      java -cp /tmp/rbtest org.miatoff.metersbox.RaceBoxParserTest
 */
public class RaceBoxParserTest {
    private static int checks = 0;

    private static void eq(String what, double got, double want, double eps) {
        checks++;
        if (Math.abs(got - want) > eps) {
            throw new AssertionError(what + ": got " + got + " want " + want);
        }
    }

    private static void eq(String what, long got, long want) {
        checks++;
        if (got != want) throw new AssertionError(what + ": got " + got + " want " + want);
    }

    private static void isTrue(String what, boolean cond) {
        checks++;
        if (!cond) throw new AssertionError(what);
    }

    private static byte[] hex(String s) {
        s = s.replace(" ", "");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // Official example packet (88 bytes: header + 80 payload + checksum).
    private static final String EXAMPLE =
            "B5 62 FF 01 50 00 A0 E7 0C 07 E6 07 01 0A 08 33"
            + " 08 37 19 00 00 00 2A AD 4D 0E 03 01 EA 0B C6 93"
            + " E1 0D 3B 37 6F 19 61 8C 09 00 0F 01 09 00 9C 03"
            + " 00 00 2C 07 00 00 23 00 00 00 00 00 00 00 D0 00"
            + " 00 00 88 A9 DD 00 2C 01 00 59 FD FF 71 00 CE 03"
            + " 2F FF 56 00 FC FF 06 DB";

    public static void main(String[] args) {
        byte[] pkt = hex(EXAMPLE);
        eq("packet length", pkt.length, 88);

        // Whole packet at once: published decoding.
        RaceBoxParser parser = new RaceBoxParser();
        List<RaceBoxParser.Sample> out = parser.feed(pkt, 0, pkt.length);
        eq("one sample", out.size(), 1);
        RaceBoxParser.Sample s = out.get(0);
        eq("iTOW", s.iTowMs, 118286240L);
        eq("fix", s.fixStatus, 3);
        isTrue("fix ok", s.fixOk);
        eq("sats", s.sats, 11);
        eq("lon", s.lonDeg, 23.2887238, 1e-7);
        eq("lat", s.latDeg, 42.6719035, 1e-7);
        eq("alt msl", s.altMslM, 590.095, 0.001);
        eq("hacc", s.hAccM, 0.924, 0.001);
        eq("speed kmh", s.speedKmh, 0.126, 0.001);
        eq("heading", s.headingDeg, 0, 1e-9);
        eq("pdop", s.pdop, 3.0, 0.001);
        isTrue("latlon valid", s.latLonValid);
        eq("battery", s.batteryPct, 89);
        isTrue("not charging", !s.charging);
        eq("gX", s.gX, -0.003, 0.0005);
        eq("gY", s.gY, 0.113, 0.0005);
        eq("gZ", s.gZ, 0.974, 0.0005);
        eq("rotX", s.rotX, -2.09, 0.001);
        eq("rotZ", s.rotZ, -0.04, 0.001);

        // Split across BLE notifications (20-byte chunks, MTU 23 style).
        RaceBoxParser split = new RaceBoxParser();
        int total = 0;
        for (int i = 0; i < pkt.length; i += 20) {
            total += split.feed(pkt, i, Math.min(20, pkt.length - i)).size();
        }
        eq("split sample", total, 1);

        // Two packets coalesced + leading garbage resync.
        byte[] two = new byte[3 + pkt.length * 2];
        two[0] = 0x00; two[1] = (byte) 0xB5; two[2] = 0x11;
        System.arraycopy(pkt, 0, two, 3, pkt.length);
        System.arraycopy(pkt, 0, two, 3 + pkt.length, pkt.length);
        eq("coalesced", new RaceBoxParser().feed(two, 0, two.length).size(), 2);

        // Corrupted checksum dropped, next good packet still parses.
        byte[] bad = pkt.clone();
        bad[40] ^= 0x01;
        byte[] badThenGood = new byte[pkt.length * 2];
        System.arraycopy(bad, 0, badThenGood, 0, pkt.length);
        System.arraycopy(pkt, 0, badThenGood, pkt.length, pkt.length);
        eq("bad checksum dropped",
                new RaceBoxParser().feed(badThenGood, 0, badThenGood.length).size(), 1);

        // live.txt GPS fields ride along without breaking Tire/LiveSeq shape.
        double[] p = {2.362, 0, 0, 0};
        boolean[] haveP = {true, false, false, false};
        String body = TpmsBridge.formatLiveText(p, haveP, new double[4], new boolean[4],
                9, s, true, 40);
        isTrue("tire first", body.startsWith("TireP1=2.362\n"));
        isTrue("gps_lat", body.contains("gps_lat=42.6719035\n"));
        isTrue("gps_lon", body.contains("gps_lon=23.2887238\n"));
        isTrue("gps_sats", body.contains("gps_sats=11\n"));
        isTrue("gps_pdop", body.contains("gps_pdop=3.00\n"));
        isTrue("connected", body.contains("racebox_connected=1\n"));
        isTrue("age", body.contains("racebox_age_ms=40\n"));
        isTrue("LiveSeq last", body.endsWith("LiveSeq=9\n"));

        // No sample yet: only connection state, no gps_ lines.
        String none = TpmsBridge.formatLiveText(new double[4], new boolean[4],
                new double[4], new boolean[4], 1, null, false, -1);
        isTrue("no gps lines", !none.contains("gps_"));
        isTrue("disconnected", none.contains("racebox_connected=0\nracebox_age_ms=-1\n"));

        System.out.println("RaceBoxParserTest: " + checks + " checks OK");
    }
}
