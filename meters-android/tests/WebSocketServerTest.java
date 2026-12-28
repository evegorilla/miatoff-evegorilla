package org.miatoff.metersbox;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * RFC 6455 WebSocket server tests (v3.1.0): handshake accept key and
 * frame encoding against the RFC examples, masked client frame decoding,
 * plus a live session over piped streams (handshake, initial snapshot,
 * push, ping/pong, close echo, wrong path, unmasked-frame rejection,
 * multi-client, 60/s coalescing) — pipes, not sockets, so the test
 * also runs where loopback TCP is unavailable.
 * Run: javac -d /tmp/wstest src/org/miatoff/metersbox/LiveWebSocketServer.java \
 *          tests/WebSocketServerTest.java
 *      java -cp /tmp/wstest org.miatoff.metersbox.WebSocketServerTest
 */
public class WebSocketServerTest {
    private static int checks = 0;

    private static void eq(String what, Object got, Object want) {
        checks++;
        if (!want.equals(got)) {
            throw new AssertionError(what + ": got <" + got + "> want <" + want + ">");
        }
    }

    private static void isTrue(String what, boolean cond) {
        checks++;
        if (!cond) throw new AssertionError(what);
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b & 0xFF));
        return sb.toString();
    }

    /** Client-to-server frame with a fixed mask, as a browser would send. */
    private static byte[] maskedFrame(int opcode, byte[] payload) {
        byte[] mask = {0x37, (byte) 0xFA, 0x21, 0x3D};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x80 | opcode);
        if (payload.length < 126) {
            out.write(0x80 | payload.length);
        } else if (payload.length <= 0xFFFF) {
            out.write(0x80 | 126);
            out.write((payload.length >>> 8) & 0xFF);
            out.write(payload.length & 0xFF);
        } else {
            out.write(0x80 | 127);
            for (int i = 7; i >= 0; i--) {
                out.write((int) ((long) payload.length >>> (i * 8)) & 0xFF);
            }
        }
        out.write(mask, 0, 4);
        for (int i = 0; i < payload.length; i++) {
            out.write(payload[i] ^ mask[i & 3]);
        }
        return out.toByteArray();
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int b = in.read();
            if (b < 0) break;
            head.write(b);
            char want = "\r\n\r\n".charAt(matched);
            matched = (b == want) ? matched + 1 : (b == '\r' ? 1 : 0);
        }
        return new String(head.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static String handshakeRequest(String path) {
        return "GET " + path + " HTTP/1.1\r\n"
                + "Host: 127.0.0.1\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"
                + "Sec-WebSocket-Version: 13\r\n\r\n";
    }

    /** One client wired to the server through pipes. */
    private static final class PipeClient {
        final PipedInputStream in = new PipedInputStream(65536);
        final PipedOutputStream out = new PipedOutputStream();

        PipeClient(final LiveWebSocketServer server, String path) throws Exception {
            final PipedInputStream serverIn = new PipedInputStream(65536);
            final PipedOutputStream serverOut = new PipedOutputStream();
            out.connect(serverIn);
            serverOut.connect(in);
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    server.handleConnection(serverIn, serverOut, new Runnable() {
                        @Override public void run() {
                            try { serverIn.close(); } catch (Exception ignored) { }
                            try { serverOut.close(); } catch (Exception ignored) { }
                        }
                    }, null);
                }
            });
            t.setDaemon(true);
            t.start();
            out.write(handshakeRequest(path).getBytes(StandardCharsets.US_ASCII));
            out.flush();
        }

        String readHead() throws Exception {
            return WebSocketServerTest.readHead(in);
        }

        void send(byte[] frame) throws Exception {
            out.write(frame);
            out.flush();
        }

        LiveWebSocketServer.Frame readFrame() throws Exception {
            return LiveWebSocketServer.readFrame(in);
        }

        /** Reads frames until the stream stays quiet for quietMs. */
        List<String> collect(long quietMs, long maxMs) throws Exception {
            List<String> got = new ArrayList<String>();
            long deadline = System.currentTimeMillis() + maxMs;
            long quietSince = System.currentTimeMillis();
            while (System.currentTimeMillis() < deadline) {
                if (in.available() > 0) {
                    got.add(new String(readFrame().payload,
                            StandardCharsets.UTF_8));
                    quietSince = System.currentTimeMillis();
                } else if (System.currentTimeMillis() - quietSince >= quietMs) {
                    break;
                } else {
                    Thread.sleep(5);
                }
            }
            return got;
        }

        void close() throws Exception {
            out.close();
            in.close();
        }
    }

    public static void main(String[] args) throws Exception {
        // --- RFC 6455 §4.2.2 example accept key ---
        eq("accept key", LiveWebSocketServer.acceptKey("dGhlIHNhbXBsZSBub25jZQ=="),
                "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=");

        // --- RFC 6455 §5.7 examples: unmasked server text "Hello" ---
        eq("encode Hello", hex(LiveWebSocketServer.encodeFrame(
                LiveWebSocketServer.OP_TEXT,
                "Hello".getBytes(StandardCharsets.US_ASCII))),
                "810548656c6c6f");
        // Length tiers: 125 inline, 126 -> 16-bit, 65536 -> 64-bit.
        byte[] f125 = LiveWebSocketServer.encodeFrame(1, new byte[125]);
        isTrue("len125 header", (f125[1] & 0xFF) == 125 && f125.length == 127);
        byte[] f126 = LiveWebSocketServer.encodeFrame(1, new byte[126]);
        eq("len126 header", hex(new byte[]{f126[0], f126[1], f126[2], f126[3]}),
                "817e007e");
        byte[] fBig = LiveWebSocketServer.encodeFrame(1, new byte[65536]);
        eq("len65536 header", hex(new byte[]{fBig[0], fBig[1], fBig[2], fBig[3],
                fBig[4], fBig[5], fBig[6], fBig[7], fBig[8], fBig[9]}),
                "817f0000000000010000");

        // --- RFC 6455 §5.7 masked client text "Hello" ---
        byte[] maskedHello = {(byte) 0x81, (byte) 0x85, 0x37, (byte) 0xFA,
                0x21, 0x3D, 0x7F, (byte) 0x9F, 0x4D, 0x51, 0x58};
        LiveWebSocketServer.Frame f = LiveWebSocketServer.readFrame(
                new ByteArrayInputStream(maskedHello));
        isTrue("masked fin/opcode", f.fin && f.opcode == 1 && f.masked);
        eq("masked payload", new String(f.payload, StandardCharsets.US_ASCII),
                "Hello");
        // Masked 16-bit-length round trip.
        byte[] payload300 = new byte[300];
        for (int i = 0; i < payload300.length; i++) payload300[i] = (byte) i;
        LiveWebSocketServer.Frame f300 = LiveWebSocketServer.readFrame(
                new ByteArrayInputStream(maskedFrame(2, payload300)));
        eq("300B payload", hex(f300.payload), hex(payload300));
        // Fragmented frames read as fin=0 text + fin=1 continuation.
        ByteArrayOutputStream frag = new ByteArrayOutputStream();
        byte[] part1 = maskedFrame(1, "Hel".getBytes(StandardCharsets.US_ASCII));
        part1[0] = 0x01; // clear FIN
        frag.write(part1);
        frag.write(maskedFrame(0, "lo".getBytes(StandardCharsets.US_ASCII)));
        InputStream fragIn = new ByteArrayInputStream(frag.toByteArray());
        LiveWebSocketServer.Frame p1 = LiveWebSocketServer.readFrame(fragIn);
        LiveWebSocketServer.Frame p2 = LiveWebSocketServer.readFrame(fragIn);
        isTrue("fragment flags", !p1.fin && p1.opcode == 1
                && p2.fin && p2.opcode == 0);
        eq("fragment payload",
                new String(p1.payload, StandardCharsets.US_ASCII)
                        + new String(p2.payload, StandardCharsets.US_ASCII),
                "Hello");

        // --- Live session over pipes ---
        final AtomicReference<String> current =
                new AtomicReference<String>("LiveSeq=1\n");
        final AtomicInteger clientEvents = new AtomicInteger(0);
        final LiveWebSocketServer server = new LiveWebSocketServer(0,
                new LiveWebSocketServer.PayloadSupplier() {
                    @Override public String get() { return current.get(); }
                },
                new LiveWebSocketServer.Listener() {
                    @Override public void onClientsChanged(int clients) {
                        clientEvents.incrementAndGet();
                    }
                });
        server.start();
        try {
            isTrue("ephemeral port", server.port() > 0);

            // Wrong path is not upgraded.
            PipeClient bad = new PipeClient(server, "/other");
            String badHead = bad.readHead();
            isTrue("wrong path 404, head=<" + badHead + ">",
                    badHead.startsWith("HTTP/1.1 404"));
            bad.close();

            PipeClient a = new PipeClient(server, "/live");
            String head = a.readHead();
            isTrue("101", head.startsWith("HTTP/1.1 101"));
            isTrue("accept header", head.contains(
                    "Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo="));

            // Initial snapshot arrives without waiting for an update.
            LiveWebSocketServer.Frame snap = a.readFrame();
            eq("snapshot", new String(snap.payload, StandardCharsets.UTF_8),
                    "LiveSeq=1\n");
            isTrue("snapshot unmasked text", !snap.masked && snap.opcode == 1);

            // Second client joins; both receive pushes.
            PipeClient b = new PipeClient(server, "/live?x=1");
            b.readHead();
            b.readFrame(); // snapshot
            long deadline = System.currentTimeMillis() + 3000;
            while (server.clientCount() != 2
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }
            eq("two clients", server.clientCount(), 2);
            server.broadcast("TireP1=2.362\nLiveSeq=2\n");
            eq("push a", new String(a.readFrame().payload,
                    StandardCharsets.UTF_8), "TireP1=2.362\nLiveSeq=2\n");
            eq("push b", new String(b.readFrame().payload,
                    StandardCharsets.UTF_8), "TireP1=2.362\nLiveSeq=2\n");

            // Ping is answered with pong carrying the same payload.
            a.send(maskedFrame(LiveWebSocketServer.OP_PING,
                    "hi".getBytes(StandardCharsets.US_ASCII)));
            LiveWebSocketServer.Frame pong = a.readFrame();
            isTrue("pong", pong.opcode == LiveWebSocketServer.OP_PONG);
            eq("pong payload", new String(pong.payload, StandardCharsets.US_ASCII),
                    "hi");

            // Coalescing: 100 instant broadcasts -> at most ~60/s on the
            // wire, and the last frame carries the latest payload.
            for (int i = 0; i < 100; i++) {
                server.broadcast("LiveSeq=" + (100 + i) + "\n");
            }
            List<String> got = a.collect(200, 2000);
            isTrue("coalesced count " + got.size(),
                    got.size() >= 1 && got.size() <= 26);
            eq("latest wins", got.get(got.size() - 1), "LiveSeq=199\n");
            b.collect(200, 2000); // drain the same burst from b

            // Unmasked client frame -> server closes with 1002.
            a.send(LiveWebSocketServer.encodeFrame(
                    LiveWebSocketServer.OP_TEXT,
                    "x".getBytes(StandardCharsets.US_ASCII)));
            LiveWebSocketServer.Frame closeA = a.readFrame();
            isTrue("unmasked close", closeA.opcode == LiveWebSocketServer.OP_CLOSE
                    && closeA.payload.length == 2
                    && ((closeA.payload[0] & 0xFF) << 8
                            | (closeA.payload[1] & 0xFF)) == 1002);
            a.close();

            // Clean close handshake is echoed; client count drops.
            b.send(maskedFrame(LiveWebSocketServer.OP_CLOSE,
                    new byte[]{0x03, (byte) 0xE8})); // 1000
            LiveWebSocketServer.Frame closeB = b.readFrame();
            isTrue("close echo", closeB.opcode == LiveWebSocketServer.OP_CLOSE
                    && closeB.payload.length == 2
                    && (closeB.payload[0] & 0xFF) == 0x03
                    && (closeB.payload[1] & 0xFF) == 0xE8);
            b.close();
            deadline = System.currentTimeMillis() + 3000;
            while (server.clientCount() != 0
                    && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }
            eq("clients cleaned up", server.clientCount(), 0);
            isTrue("client events fired", clientEvents.get() >= 4);
        } finally {
            server.stop();
        }
        System.out.println("WebSocketServerTest: " + checks + " checks OK");
    }
}
