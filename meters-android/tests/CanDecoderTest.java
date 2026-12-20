package org.miatoff.metersbox;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hand-built frame tests for CanDecoder (DBC Motorola @0 bit numbering).
 * Run: javac -d /tmp/cantest src/.../CanDecoder.java tests/CanDecoderTest.java
 *      java -cp /tmp/cantest org.miatoff.metersbox.CanDecoderTest
 * Frames below were computed by hand from the DBC start bits/scales, not by
 * running the decoder backwards.
 */
public class CanDecoderTest {
    private static int checks = 0;

    private static byte[] hex(String s) {
        byte[] d = new byte[s.length() / 2];
        for (int i = 0; i < d.length; i++) {
            d[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return d;
    }

    private static Map<String, Double> decode(int id, String frame) {
        Map<String, Double> out = new LinkedHashMap<String, Double>();
        if (!CanDecoder.decode(id, hex(frame), out)) throw new AssertionError("unknown id " + id);
        return out;
    }

    private static void eq(String what, double got, double want, double tol) {
        checks++;
        if (Math.abs(got - want) > tol) {
            throw new AssertionError(what + ": got " + got + " want " + want);
        }
    }

    private static void eqLong(String what, long got, long want) {
        checks++;
        if (got != want) throw new AssertionError(what + ": got " + got + " want " + want);
    }

    public static void main(String[] args) {
        // --- extract(): alignment and byte-crossing (sawtooth) cases ---
        eqLong("7|16 bytes0-1", CanDecoder.extract(hex("2EE0000000000000"), 7, 16), 0x2EE0);
        eqLong("23|16 bytes2-3", CanDecoder.extract(hex("0000840800000000"), 23, 16), 0x8408);
        eqLong("19|3 byte2 bits3-1", CanDecoder.extract(hex("0000060000000000"), 19, 3), 3);
        eqLong("22|7 byte2 bits6-0", CanDecoder.extract(hex("0000A80000000000"), 22, 7), 40);
        // 14|8: byte1 bits6-0 (1010101) then byte2 bit7 (1) -> 10101011
        eqLong("14|8 crosses byte", CanDecoder.extract(hex("0055800000000000"), 14, 8), 0xAB);
        eqLong("47|8 byte5", CanDecoder.extract(hex("0000000000700000"), 47, 8), 0x70);
        eqLong("out of frame", CanDecoder.extract(hex("00"), 23, 16), -1);

        // --- 0x202 PCM: rpm 3000 (raw 12000), speed 60 (raw 6000), APP 50% (raw 32000) ---
        Map<String, Double> m = decode(0x202, "2EE017707D000000");
        eq("rpm", m.get("rpm"), 3000, 0.01);
        eq("speed", m.get("speed"), 60, 0.01);
        eq("throttle202", m.get("throttle"), 50, 0.01);

        // --- 0x167 APP 50% (raw 500 in top 10 bits of bytes0-1) ---
        eq("throttle167", decode(0x167, "7D00000000000000").get("throttle"), 50, 0.01);

        // --- 0x078: gLong +0.5G (raw 0xDF40+0x3D0=0xE310), brake 10 bar (raw 50000) ---
        m = decode(0x078, "E3100000C3500000");
        eq("gLong", m.get("gLong"), 0.5, 0.001);
        eq("brake", m.get("brake"), 10, 0.01);
        // at rest: raw 0xDF40 -> 0G; brake raw 40000 -> 0 bar
        m = decode(0x078, "DF4000009C400000");
        eq("gLong rest", m.get("gLong"), 0, 0.001);
        eq("brake rest", m.get("brake"), 0, 0.01);

        // --- 0x079: DBC gLat -0.5G (raw 0xDB70), DBC yaw -10 deg/s (raw 467, bytes3-4);
        //     Meters convention flips both signs -> +0.5G, +10 deg/s (right turn) ---
        m = decode(0x079, "DB700001D3000000");
        eq("gLat", m.get("gLat"), 0.5, 0.001);
        eq("yaw", m.get("yaw"), 10, 0.2);

        // --- 0x082 steer +90 deg (raw 33800, bytes2-3); centre raw 32000 -> 0 ---
        eq("steer", decode(0x082, "0000840800000000").get("steer"), 90, 0.01);
        eq("steer centre", decode(0x082, "00007D0000000000").get("steer"), 0, 0.01);

        // --- 0x09E fuel raw 112 -> 22.4 L -> 49.78% of 45 L ---
        eq("fuel", decode(0x09E, "0000000000700000").get("fuel"), 22.4 / 45 * 100, 0.01);

        // --- 0x0FD gear 3; gear 7 ignored ---
        eq("gear", decode(0x0FD, "0000060000000000").get("gear"), 3, 0);
        checks++;
        if (decode(0x0FD, "00000E0000000000").containsKey("gear")) {
            throw new AssertionError("gear 7 must be ignored");
        }

        // --- 0x215 wheel speeds 60/61/62/63 km/h (raw 16000/16100/16200/16300) ---
        m = decode(0x215, "3E803EE43F483FAC");
        eq("wheel1", m.get("wheel1"), 60, 0.01);
        eq("wheel2", m.get("wheel2"), 61, 0.01);
        eq("wheel3", m.get("wheel3"), 62, 0.01);
        eq("wheel4", m.get("wheel4"), 63, 0.01);

        // --- 0x420 coolant 89 (raw 129), ambient 20 (raw 12880, bytes6-7) ---
        m = decode(0x420, "8100000000003250");
        eq("coolant", m.get("coolant"), 89, 0.01);
        eq("outside", m.get("outside"), 20, 0.01);

        // --- 0x4FA iat 31 (raw 71, byte4) ---
        eq("iat", decode(0x4FA, "0000000047000000").get("iat"), 31, 0.01);

        System.out.println("CanDecoderTest: " + checks + " checks OK");
    }
}
