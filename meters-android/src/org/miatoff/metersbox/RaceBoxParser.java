package org.miatoff.metersbox;

import java.util.ArrayList;
import java.util.List;

/**
 * RaceBox Mini/Mini S/Micro BLE data-message parser (pure, unit-testable).
 *
 * Protocol: RaceBox BLE Protocol Documentation Revision 9
 * (https://www.racebox.pro/products/mini-micro-protocol-documentation).
 * UART-over-BLE (Nordic UART service 6E400001-...), packets in u-blox UBX
 * framing: B5 62, class, ID, payload length (LE u16), payload, Fletcher
 * checksum over class..payload. Live data message class 0xFF ID 0x01,
 * 80-byte payload, up to 25 Hz, little-endian integer fields.
 * BLE notifications may split or coalesce packets, so feed() buffers and
 * reassembles; bad checksums are dropped and the stream resynchronises.
 */
final class RaceBoxParser {
    static final int CLASS_DATA = 0xFF;
    static final int ID_DATA = 0x01;
    static final int PAYLOAD_LEN = 80;

    /** One decoded live data message. */
    static final class Sample {
        long iTowMs;
        int fixStatus;          // 0 no fix, 2 2D, 3 3D
        boolean fixOk;          // fix status flags bit0
        boolean headingValid;   // fix status flags bit5
        int sats;
        double latDeg, lonDeg;  // 1e-7 deg
        boolean latLonValid;    // lat/lon flags bit0 == 0
        double altMslM;         // mm -> m
        double hAccM, vAccM;    // mm -> m
        double speedKmh;        // mm/s -> km/h
        double headingDeg;      // 1e-5 deg, 0 = north
        double pdop;            // 1e-2
        int batteryPct;         // Mini/Mini S: low 7 bits; -1 unknown
        boolean charging;       // Mini/Mini S: MSB
        double gX, gY, gZ;      // milli-g -> g (X front/back, Y right/left, Z up/down)
        double rotX, rotY, rotZ; // centi-deg/s -> deg/s (roll/pitch/yaw)
    }

    private byte[] buf = new byte[1024];
    private int len = 0;

    /** Feed raw notification bytes; returns every complete valid sample. */
    List<Sample> feed(byte[] data, int off, int n) {
        List<Sample> out = new ArrayList<Sample>();
        if (len + n > buf.length) {
            byte[] bigger = new byte[Math.max(buf.length * 2, len + n)];
            System.arraycopy(buf, 0, bigger, 0, len);
            buf = bigger;
        }
        System.arraycopy(data, off, buf, len, n);
        len += n;
        int pos = 0;
        while (true) {
            // Resynchronise on B5 62.
            while (pos + 1 < len && !((buf[pos] & 0xFF) == 0xB5 && (buf[pos + 1] & 0xFF) == 0x62)) pos++;
            if (len - pos < 6) break;
            int payloadLen = u16(pos + 4);
            if (payloadLen > 504) { pos++; continue; } // implausible: resync
            int total = 6 + payloadLen + 2;
            if (len - pos < total) break; // wait for the rest
            int cls = buf[pos + 2] & 0xFF, id = buf[pos + 3] & 0xFF;
            if (checksumOk(pos, total)) {
                if (cls == CLASS_DATA && id == ID_DATA && payloadLen == PAYLOAD_LEN) {
                    out.add(decode(pos + 6));
                }
                pos += total;
            } else {
                pos++; // damaged packet: resync after first sync byte
            }
        }
        if (pos > 0) {
            System.arraycopy(buf, pos, buf, 0, len - pos);
            len -= pos;
        }
        return out;
    }

    private boolean checksumOk(int start, int total) {
        int a = 0, b = 0;
        for (int i = start + 2; i < start + total - 2; i++) {
            a = (a + (buf[i] & 0xFF)) & 0xFF;
            b = (b + a) & 0xFF;
        }
        return a == (buf[start + total - 2] & 0xFF) && b == (buf[start + total - 1] & 0xFF);
    }

    private Sample decode(int p) { // p = payload offset in buf
        Sample s = new Sample();
        s.iTowMs = u32(p);
        s.fixStatus = buf[p + 20] & 0xFF;
        int fixFlags = buf[p + 21] & 0xFF;
        s.fixOk = (fixFlags & 0x01) != 0;
        s.headingValid = (fixFlags & 0x20) != 0;
        s.sats = buf[p + 23] & 0xFF;
        s.lonDeg = i32(p + 24) / 1e7;
        s.latDeg = i32(p + 28) / 1e7;
        s.altMslM = i32(p + 36) / 1000.0;
        s.hAccM = u32(p + 40) / 1000.0;
        s.vAccM = u32(p + 44) / 1000.0;
        s.speedKmh = i32(p + 48) * 0.0036; // mm/s -> km/h
        s.headingDeg = i32(p + 52) / 1e5;
        s.pdop = u16(p + 64) / 100.0;
        s.latLonValid = (buf[p + 66] & 0x01) == 0;
        int batt = buf[p + 67] & 0xFF;
        s.charging = (batt & 0x80) != 0;
        s.batteryPct = batt & 0x7F;
        s.gX = i16(p + 68) / 1000.0;
        s.gY = i16(p + 70) / 1000.0;
        s.gZ = i16(p + 72) / 1000.0;
        s.rotX = i16(p + 74) / 100.0;
        s.rotY = i16(p + 76) / 100.0;
        s.rotZ = i16(p + 78) / 100.0;
        return s;
    }

    private int u16(int o) { return (buf[o] & 0xFF) | ((buf[o + 1] & 0xFF) << 8); }
    private int i16(int o) { return (short) u16(o); }
    private int i32(int o) {
        return (buf[o] & 0xFF) | ((buf[o + 1] & 0xFF) << 8)
                | ((buf[o + 2] & 0xFF) << 16) | (buf[o + 3] << 24);
    }
    private long u32(int o) { return i32(o) & 0xFFFFFFFFL; }
}
