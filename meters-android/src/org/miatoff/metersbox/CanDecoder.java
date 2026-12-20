package org.miatoff.metersbox;

import java.util.Map;

/**
 * Decodes HS-CAN broadcast frames per MX5ND_6thGenMazda_HSCAN.dbc
 * (CAN_DBC_6thGenMazda by berumiya 990S labo, CC-BY 4.0,
 * https://github.com/berumiya/CAN_DBC_6thGenMazda).
 *
 * All signals used here are @0+ (Motorola big-endian, unsigned). In DBC
 * Motorola numbering the start bit is the signal's MSB; bit positions run
 * 7..0 within a byte, then jump to the next byte's MSB (15, 23, ...).
 * E.g. 7|16 is bytes 0-1, 23|16 is bytes 2-3, 19|3 is byte 2 bits 3-1.
 *
 * Output is Meters channel keys in canonical units (see meters/js/data.js):
 * gLat/yaw positive = turning right, gLong positive = accelerating. The DBC
 * does not state a sign convention; following the CMU collector's provisional
 * convention (raw lateral/yaw positive = left), gLat and yaw are negated
 * here. Verify in the car (right turn should read positive) and flip if not.
 */
final class CanDecoder {
    private CanDecoder() { }

    /** CAN IDs (11-bit) the collector asks the adapter to pass. */
    static final int[] IDS = {
            0x078, // ABS: longitudinal acc, brake pressure
            0x079, // ABS: lateral acc, yaw rate
            0x082, // SSU: steering wheel absolute angle
            0x09E, // IC: fuel tank litres
            0x0FD, // PCM: MT gear actual
            0x167, // PCM: accelerator pedal position
            0x202, // PCM: rpm, vehicle speed, accelerator pedal
            0x215, // ABS: wheel speeds 1-4
            0x420, // PCM: coolant temp, ambient temp
            0x4FA, // PCM: intake air temp
    };

    /** Extracts an unsigned Motorola (@0) signal. Returns -1 if out of frame. */
    static long extract(byte[] data, int startBit, int length) {
        long value = 0;
        int pos = startBit;
        for (int i = 0; i < length; i++) {
            int byteIndex = pos / 8;
            if (byteIndex < 0 || byteIndex >= data.length) return -1;
            int bit = (data[byteIndex] >> (pos % 8)) & 1;
            value = (value << 1) | bit;
            // Next bit: down within the byte, then jump to next byte's MSB.
            pos = (pos % 8 == 0) ? pos + 15 : pos - 1;
        }
        return value;
    }

    private static double sig(byte[] d, int start, int len, double scale, double offset) {
        long raw = extract(d, start, len);
        return raw < 0 ? Double.NaN : raw * scale + offset;
    }

    private static void put(Map<String, Double> out, String key, double value) {
        if (!Double.isNaN(value)) out.put(key, value);
    }

    /**
     * Decodes one frame into channel values. Returns true if the ID is known.
     * Wheel speeds land in wheel1..wheel4 (km/h); Meters has no channel for
     * them, the caller may use their average as a speed fallback.
     */
    static boolean decode(int id, byte[] d, Map<String, Double> out) {
        switch (id) {
            case 0x078: { // HS_ABS
                put(out, "gLong", sig(d, 7, 16, 0.000512295, -29.2787));   // G
                double brake = sig(d, 39, 16, 0.001, -40);                  // bar
                if (!Double.isNaN(brake)) put(out, "brake", Math.max(0, brake));
                return true;
            }
            case 0x079: { // HS_ABS
                double gLat = sig(d, 7, 16, 0.000512295, -29.2787);         // G
                double yaw = sig(d, 31, 16, 0.223437, -114.4);              // deg/s
                if (!Double.isNaN(gLat)) put(out, "gLat", -gLat);
                if (!Double.isNaN(yaw)) put(out, "yaw", -yaw);
                return true;
            }
            case 0x082: // HS_SSU steering angle, deg
                put(out, "steer", sig(d, 23, 16, 0.05, -1600));
                return true;
            case 0x09E: { // HS_IC fuel tank, litres -> % of 45 L tank (ND)
                double litres = sig(d, 47, 8, 0.2, 0);
                if (!Double.isNaN(litres) && litres <= 50) {
                    put(out, "fuel", Math.min(100, litres / 45.0 * 100.0));
                }
                return true;
            }
            case 0x0FD: { // HS_PCM MT gear actual (0=N, 1-6; 7 ignored: R or invalid, unverified)
                long gear = extract(d, 19, 3);
                if (gear >= 0 && gear <= 6) put(out, "gear", gear);
                return true;
            }
            case 0x167: // HS_PCM accelerator pedal, %
                put(out, "throttle", sig(d, 7, 10, 0.1, 0));
                return true;
            case 0x202: // HS_PCM
                put(out, "rpm", sig(d, 7, 16, 0.25, 0));
                put(out, "speed", sig(d, 23, 16, 0.01, 0));                 // km/h
                put(out, "throttle", sig(d, 39, 16, 0.0015625, 0));         // %
                return true;
            case 0x215: // HS_ABS wheel speeds, km/h
                put(out, "wheel1", sig(d, 7, 16, 0.01, -100));
                put(out, "wheel2", sig(d, 23, 16, 0.01, -100));
                put(out, "wheel3", sig(d, 39, 16, 0.01, -100));
                put(out, "wheel4", sig(d, 55, 16, 0.01, -100));
                return true;
            case 0x420: { // HS_PCM
                double coolant = sig(d, 7, 8, 1, -40);
                if (!Double.isNaN(coolant) && coolant <= 150) put(out, "coolant", coolant);
                double ambient = sig(d, 55, 16, 0.25, -3200);
                if (!Double.isNaN(ambient) && ambient >= -40 && ambient <= 60) {
                    put(out, "outside", ambient);
                }
                return true;
            }
            case 0x4FA: { // HS_PCM intake air temp
                double iat = sig(d, 39, 8, 1, -40);
                if (!Double.isNaN(iat) && iat <= 120) put(out, "iat", iat);
                return true;
            }
            default:
                return false;
        }
    }
}
