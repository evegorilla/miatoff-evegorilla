package org.miatoff.metersbox;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal RFC 6455 WebSocket server (v3.1.0), pure Java, no libraries and
 * no Android APIs so it unit-tests on the host. Serves the same
 * key=value live text as HTTP :8765/live.txt as text frames on
 * ws://<device IP>:8766/live, pushed on every live-data update.
 *
 * Pushes are coalesced to at most 60 per second (latest payload wins),
 * so the 25 Hz RaceBox GPS stream passes through whole while faster
 * OBD flushes collapse. Each client has a single-slot mailbox and its
 * own writer thread, so one stuck client cannot stall the others.
 * Client frames must be masked (RFC 6455 §5.1); ping is answered with
 * pong, close is echoed, fragmented messages are reassembled and
 * discarded (clients are not expected to send data).
 */
final class LiveWebSocketServer {
    interface PayloadSupplier {
        String get();
    }

    interface Listener {
        void onClientsChanged(int clients);
    }

    static final int OP_CONTINUATION = 0x0;
    static final int OP_TEXT = 0x1;
    static final int OP_BINARY = 0x2;
    static final int OP_CLOSE = 0x8;
    static final int OP_PING = 0x9;
    static final int OP_PONG = 0xA;

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_HANDSHAKE_BYTES = 16384;
    private static final int MAX_MESSAGE_BYTES = 1024 * 1024;
    /** 16.7 ms between dispatches: at most 60 pushes per second. */
    private static final long MIN_DISPATCH_INTERVAL_NS = 16_700_000L;

    private final int requestedPort;
    private final PayloadSupplier initialPayload;
    private final Listener listener;
    private final Set<Client> clients =
            ConcurrentHashMap.newKeySet();
    private final AtomicBoolean running = new AtomicBoolean(false);

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private Thread dispatchThread;

    // Coalescing mailbox between broadcast() callers and the dispatcher.
    private final Object dispatchLock = new Object();
    private String pendingPayload;
    private long lastDispatchNs;

    LiveWebSocketServer(int port, PayloadSupplier initialPayload, Listener listener) {
        this.requestedPort = port;
        this.initialPayload = initialPayload;
        this.listener = listener;
    }

    /** Binds synchronously (throws if the port is taken), then accepts. */
    void start() throws IOException {
        if (!running.compareAndSet(false, true)) return;
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(requestedPort));
        } catch (IOException e) {
            running.set(false);
            throw e;
        }
        acceptThread = new Thread(new Runnable() {
            @Override public void run() { acceptLoop(); }
        }, "racelink-ws-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        dispatchThread = new Thread(new Runnable() {
            @Override public void run() { dispatchLoop(); }
        }, "racelink-ws-dispatch");
        dispatchThread.setDaemon(true);
        dispatchThread.start();
    }

    void stop() {
        if (!running.compareAndSet(true, false)) return;
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) { }
            serverSocket = null;
        }
        synchronized (dispatchLock) {
            pendingPayload = null;
            dispatchLock.notifyAll();
        }
        for (Client c : clients) c.close();
        clients.clear();
        notifyClientsChanged();
    }

    boolean isRunning() { return running.get(); }

    int port() {
        return serverSocket != null ? serverSocket.getLocalPort() : requestedPort;
    }

    int clientCount() { return clients.size(); }

    /**
     * Queues a payload for push to all clients. Non-blocking; if pushes
     * arrive faster than 60/s only the latest is dispatched.
     */
    void broadcast(String payload) {
        if (!running.get() || payload == null) return;
        synchronized (dispatchLock) {
            pendingPayload = payload;
            dispatchLock.notifyAll();
        }
    }

    private void dispatchLoop() {
        while (running.get()) {
            String payload;
            synchronized (dispatchLock) {
                while (running.get() && pendingPayload == null) {
                    try { dispatchLock.wait(); }
                    catch (InterruptedException e) { return; }
                }
                if (!running.get()) return;
                // Rate limit: wait out the rest of the 1/60 s slot,
                // letting newer payloads replace the pending one.
                long waitNs;
                while ((waitNs = lastDispatchNs + MIN_DISPATCH_INTERVAL_NS
                        - System.nanoTime()) > 0) {
                    try {
                        dispatchLock.wait(waitNs / 1_000_000L,
                                (int) (waitNs % 1_000_000L));
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (!running.get()) return;
                }
                payload = pendingPayload;
                pendingPayload = null;
                lastDispatchNs = System.nanoTime();
            }
            for (Client c : clients) c.offer(payload);
        }
    }

    private void acceptLoop() {
        while (running.get()) {
            final Socket socket;
            try {
                socket = serverSocket.accept();
            } catch (IOException e) {
                return; // closed by stop(), or unrecoverable
            }
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        socket.setTcpNoDelay(true);
                        socket.setKeepAlive(true);
                        socket.setSoTimeout(5000); // handshake promptly
                        handleConnection(socket.getInputStream(),
                                socket.getOutputStream(), new Runnable() {
                                    @Override public void run() {
                                        try { socket.close(); }
                                        catch (IOException ignored) { }
                                    }
                                }, new Runnable() {
                                    @Override public void run() {
                                        try { socket.setSoTimeout(0); }
                                        catch (IOException ignored) { }
                                    }
                                });
                    } catch (IOException ignored) {
                        try { socket.close(); } catch (IOException ignored2) { }
                    }
                }
            }, "racelink-ws-client");
            t.setDaemon(true);
            t.start();
        }
    }

    private void notifyClientsChanged() {
        if (listener != null) listener.onClientsChanged(clients.size());
    }

    // ------------------------------------------------------------ handshake

    /** Sec-WebSocket-Accept value for a Sec-WebSocket-Key (RFC 6455 §4.2.2). */
    static String acceptKey(String key) {
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest((key.trim() + GUID)
                    .getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-1 unavailable", e);
        }
    }

    /**
     * Reads an HTTP upgrade request and returns the Sec-WebSocket-Key,
     * or null after writing an error response (wrong path, not an
     * upgrade, missing key, unsupported version).
     */
    static String handshake(InputStream in, OutputStream out) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0; // progress matching "\r\n\r\n"
        while (matched < 4) {
            int b = in.read();
            if (b < 0) throw new EOFException("handshake EOF");
            head.write(b);
            if (head.size() > MAX_HANDSHAKE_BYTES) {
                writeHttpError(out, 431, "Request Header Fields Too Large");
                return null;
            }
            char want = "\r\n\r\n".charAt(matched);
            matched = (b == want) ? matched + 1 : (b == '\r' ? 1 : 0);
        }
        String[] lines = new String(head.toByteArray(), StandardCharsets.US_ASCII)
                .split("\r\n");
        String[] request = lines[0].split(" ");
        String path = request.length >= 2 ? request[1] : "";
        if (!"GET".equals(request[0])
                || !(path.equals("/live") || path.startsWith("/live?"))) {
            writeHttpError(out, 404, "Not Found");
            return null;
        }
        String key = null;
        boolean upgrade = false;
        String version = null;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon < 0) continue;
            String name = lines[i].substring(0, colon).trim()
                    .toLowerCase(Locale.US);
            String value = lines[i].substring(colon + 1).trim();
            if (name.equals("sec-websocket-key")) key = value;
            else if (name.equals("upgrade")
                    && value.toLowerCase(Locale.US).contains("websocket")) {
                upgrade = true;
            } else if (name.equals("sec-websocket-version")) version = value;
        }
        if (!upgrade || key == null || key.isEmpty()) {
            writeHttpError(out, 400, "Bad Request");
            return null;
        }
        if (version != null && !version.equals("13")) {
            String resp = "HTTP/1.1 426 Upgrade Required\r\n"
                    + "Sec-WebSocket-Version: 13\r\nContent-Length: 0\r\n\r\n";
            out.write(resp.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            return null;
        }
        String resp = "HTTP/1.1 101 Switching Protocols\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + acceptKey(key) + "\r\n\r\n";
        out.write(resp.getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return key;
    }

    private static void writeHttpError(OutputStream out, int code, String text)
            throws IOException {
        String resp = "HTTP/1.1 " + code + " " + text
                + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
        out.write(resp.getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    // ------------------------------------------------------------ framing

    static final class Frame {
        final boolean fin;
        final int opcode;
        final boolean masked;
        final byte[] payload;

        Frame(boolean fin, int opcode, boolean masked, byte[] payload) {
            this.fin = fin;
            this.opcode = opcode;
            this.masked = masked;
            this.payload = payload;
        }
    }

    /** Server-to-client frame: FIN set, never masked (RFC 6455 §5.1). */
    static byte[] encodeFrame(int opcode, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(payload.length + 10);
        out.write(0x80 | opcode);
        if (payload.length < 126) {
            out.write(payload.length);
        } else if (payload.length <= 0xFFFF) {
            out.write(126);
            out.write((payload.length >>> 8) & 0xFF);
            out.write(payload.length & 0xFF);
        } else {
            out.write(127);
            long len = payload.length;
            for (int i = 7; i >= 0; i--) out.write((int) (len >>> (i * 8)) & 0xFF);
        }
        out.write(payload, 0, payload.length);
        return out.toByteArray();
    }

    /**
     * Reads one frame, unmasking the payload. Throws ProtocolException
     * (carrying the close code to send) on RSV bits, oversized control
     * frames or oversized payloads; the caller checks masking/opcode.
     */
    static Frame readFrame(InputStream in) throws IOException {
        int b0 = in.read();
        if (b0 < 0) throw new EOFException("frame EOF");
        int b1 = readByte(in);
        if ((b0 & 0x70) != 0) throw new ProtocolException(1002, "RSV bits set");
        boolean fin = (b0 & 0x80) != 0;
        int opcode = b0 & 0x0F;
        boolean masked = (b1 & 0x80) != 0;
        long len = b1 & 0x7F;
        if (len == 126) {
            len = ((long) readByte(in) << 8) | readByte(in);
        } else if (len == 127) {
            len = 0;
            for (int i = 0; i < 8; i++) len = (len << 8) | readByte(in);
            if (len < 0) throw new ProtocolException(1002, "negative length");
        }
        boolean control = opcode >= 0x8;
        if (control && (!fin || len > 125)) {
            throw new ProtocolException(1002, "bad control frame");
        }
        if (len > MAX_MESSAGE_BYTES) {
            throw new ProtocolException(1009, "message too big");
        }
        byte[] mask = null;
        if (masked) {
            mask = new byte[4];
            readFully(in, mask);
        }
        byte[] payload = new byte[(int) len];
        readFully(in, payload);
        if (masked) {
            for (int i = 0; i < payload.length; i++) {
                payload[i] = (byte) (payload[i] ^ mask[i & 3]);
            }
        }
        return new Frame(fin, opcode, masked, payload);
    }

    private static int readByte(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException("frame EOF");
        return b;
    }

    private static void readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) throw new EOFException("frame EOF");
            off += n;
        }
    }

    static final class ProtocolException extends IOException {
        final int closeCode;

        ProtocolException(int closeCode, String message) {
            super(message);
            this.closeCode = closeCode;
        }
    }

    // ------------------------------------------------------------ client

    /**
     * Runs one client connection over already-open streams (the accept
     * loop passes socket streams; tests pass pipes). onClose must
     * unblock any pending read/write, e.g. by closing the socket.
     * onEstablished runs after a successful handshake (may be null).
     */
    void handleConnection(InputStream in, OutputStream out,
                          Runnable onClose, Runnable onEstablished) {
        new Client(in, out, onClose, onEstablished).run();
    }

    private final class Client {
        private final InputStream in;
        private final OutputStream out;
        private final Runnable onClose;
        private final Runnable onEstablished;
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final Object sendLock = new Object();
        private final Object mailboxLock = new Object();
        private String mailbox; // latest payload waiting for the writer

        Client(InputStream in, OutputStream out,
               Runnable onClose, Runnable onEstablished) {
            this.in = in;
            this.out = out;
            this.onClose = onClose;
            this.onEstablished = onEstablished;
        }

        void run() {
            try {
                if (handshake(in, out) == null) return;
                if (onEstablished != null) onEstablished.run();
                clients.add(this);
                notifyClientsChanged();
                // Current snapshot immediately; later updates are pushed.
                String initial = initialPayload != null ? initialPayload.get() : null;
                if (initial != null) offer(initial);
                Thread writer = new Thread(new Runnable() {
                    @Override public void run() { writeLoop(); }
                }, "racelink-ws-writer");
                writer.setDaemon(true);
                writer.start();
                readLoop(in);
            } catch (IOException ignored) {
                // Dropped or protocol error already answered in readLoop.
            } finally {
                close();
            }
        }

        /** Non-blocking: replaces any payload the writer has not sent yet. */
        void offer(String payload) {
            synchronized (mailboxLock) {
                mailbox = payload;
                mailboxLock.notifyAll();
            }
        }

        private void writeLoop() {
            while (!closed.get()) {
                String payload;
                synchronized (mailboxLock) {
                    while (!closed.get() && mailbox == null) {
                        try { mailboxLock.wait(); }
                        catch (InterruptedException e) { return; }
                    }
                    if (closed.get()) return;
                    payload = mailbox;
                    mailbox = null;
                }
                if (!sendFrame(OP_TEXT,
                        payload.getBytes(StandardCharsets.UTF_8))) {
                    close();
                    return;
                }
            }
        }

        private void readLoop(InputStream in) throws IOException {
            int fragmentOpcode = -1;
            int fragmentBytes = 0;
            try {
                while (!closed.get()) {
                    Frame f = readFrame(in);
                    if (!f.masked) {
                        // RFC 6455 §5.1: server must close on unmasked frames.
                        sendClose(1002);
                        return;
                    }
                    switch (f.opcode) {
                        case OP_PING:
                            if (!sendFrame(OP_PONG, f.payload)) return;
                            break;
                        case OP_PONG:
                            break;
                        case OP_CLOSE:
                            // Echo the close (same payload), then hang up.
                            sendFrame(OP_CLOSE, f.payload);
                            return;
                        case OP_TEXT:
                        case OP_BINARY:
                            if (fragmentOpcode != -1) {
                                sendClose(1002);
                                return;
                            }
                            if (!f.fin) {
                                fragmentOpcode = f.opcode;
                                fragmentBytes = f.payload.length;
                            }
                            // Complete message: clients send no data we
                            // act on, so it is discarded.
                            break;
                        case OP_CONTINUATION:
                            if (fragmentOpcode == -1) {
                                sendClose(1002);
                                return;
                            }
                            fragmentBytes += f.payload.length;
                            if (fragmentBytes > MAX_MESSAGE_BYTES) {
                                sendClose(1009);
                                return;
                            }
                            if (f.fin) fragmentOpcode = -1;
                            break;
                        default:
                            sendClose(1002);
                            return;
                    }
                }
            } catch (ProtocolException e) {
                sendClose(e.closeCode);
            }
        }

        private void sendClose(int code) {
            sendFrame(OP_CLOSE,
                    new byte[]{(byte) (code >>> 8), (byte) code});
        }

        /** Serialized with pong/close writes from the reader thread. */
        private boolean sendFrame(int opcode, byte[] payload) {
            synchronized (sendLock) {
                if (closed.get()) return false;
                try {
                    out.write(encodeFrame(opcode, payload));
                    out.flush();
                    return true;
                } catch (IOException e) {
                    return false;
                }
            }
        }

        void close() {
            if (!closed.compareAndSet(false, true)) return;
            boolean wasMember = clients.remove(this);
            if (onClose != null) onClose.run();
            synchronized (mailboxLock) { mailboxLock.notifyAll(); }
            if (wasMember) notifyClientsChanged();
        }
    }
}
