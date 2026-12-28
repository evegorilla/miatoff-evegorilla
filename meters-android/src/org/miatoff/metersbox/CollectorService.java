package org.miatoff.metersbox;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Foreground service owning the collector (v2.0): Bluetooth SPP to the
 * OBDLink MX+, CAN monitor / OBD polling, trip/econ and the TPMS bridge
 * HTTP server on :8765. It keeps running when the user switches to
 * another app (TMap etc.); MainActivity only displays values, delivered
 * through the static Listener while it is alive. Latest channel values
 * are kept in `latest` so a re-opened Activity paints immediately.
 * Collector logic moved unchanged from MainActivity (v1.9); see
 * CanDecoder.java for the DBC decoding notes.
 */
public class CollectorService extends Service {
    public static final String ACTION_START = "org.miatoff.metersbox.START";
    public static final String ACTION_STOP = "org.miatoff.metersbox.STOP";
    public static final String EXTRA_ADDRESS = "address";

    public interface Listener {
        void onValues(Map<String, Double> values);
        void onStatus(String status, String bridgeInfo, boolean running);
    }

    private static volatile Listener listener;
    private static volatile CollectorService instance;
    private static final Map<String, Double> latest = new LinkedHashMap<String, Double>();

    public static void setListener(Listener l) { listener = l; }
    public static boolean isRunning() {
        CollectorService s = instance;
        return s != null && s.running.get();
    }
    public static Map<String, Double> latestValues() {
        synchronized (latest) { return new LinkedHashMap<String, Double>(latest); }
    }
    public static void resetTrip() {
        CollectorService s = instance;
        if (s != null) {
            s.tripEcon.reset();
            s.saveTrip(true);
            s.put("trip", 0);
            s.flush(true);
            s.setStatus("트립/연비 초기화됨");
        }
    }
    public static void saveTripNow() {
        CollectorService s = instance;
        if (s != null) s.saveTrip(true);
    }

    public static void start(Context ctx, String address) {
        if (address != null) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_DEVICE_ADDRESS, address).apply();
        }
        Intent i = new Intent(ctx, CollectorService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_ADDRESS, address);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        Intent i = new Intent(ctx, CollectorService.class);
        i.setAction(ACTION_STOP);
        ctx.startService(i);
    }

    // ------------------------------------------------------ auto-start (v3.1.0)

    static final String PREFS = "metersbox";
    private static final String KEY_AUTO_START = "autoStart";
    private static final String KEY_DEVICE_ADDRESS = "deviceAddress";

    /** Boot / app-launch auto-start toggle; default ON, as app launch
     *  already auto-started before the toggle existed. */
    public static boolean autoStartEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_START, true);
    }

    public static void setAutoStartEnabled(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AUTO_START, enabled).apply();
    }

    /**
     * Device to auto-start with: the last one the collector ran with,
     * else a bonded device whose name contains OBDLINK. Null if none
     * (or Bluetooth permission is missing, e.g. never granted).
     */
    public static String autoStartAddress(Context ctx) {
        String saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_DEVICE_ADDRESS, null);
        if (saved != null && !saved.isEmpty()) return saved;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) return null;
            for (BluetoothDevice d : adapter.getBondedDevices()) {
                String name = d.getName();
                if (name != null
                        && name.toUpperCase(Locale.US).contains("OBDLINK")) {
                    return d.getAddress();
                }
            }
        } catch (SecurityException ignored) {
            // BLUETOOTH_CONNECT not granted yet; user starts it manually once.
        }
        return null;
    }

    /**
     * Starts the collector if the toggle is ON and a device is known.
     * Returns false when the toggle is OFF, no device is known, or the
     * platform refuses the background foreground-service start (the
     * boot receiver then falls back to opening the app).
     */
    public static boolean startIfAutoStart(Context ctx) {
        if (!autoStartEnabled(ctx) || isRunning()) return isRunning();
        String address = autoStartAddress(ctx);
        if (address == null) return false;
        try {
            start(ctx, address);
            return true;
        } catch (RuntimeException e) {
            // ForegroundServiceStartNotAllowedException on Android 12+.
            return false;
        }
    }

    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int HTTP_PORT = 8765;
    private static final int WS_PORT = 8766;
    private static final int[] TPMS_PIDS = {0x2A05, 0x2A06, 0x2A07, 0x2A08, 0x2A0A, 0x2A0B, 0x2A0C, 0x2A0D};
    private static final int NOTIF_ID = 1;
    private static final String CHANNEL_ID = "collector";

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String status = "중지됨";
    private volatile String bridgeInfo = "";
    private Thread worker;
    private volatile BluetoothSocket activeSocket;
    private PowerManager.WakeLock wakeLock;

    private final Map<String, Double> pending = new LinkedHashMap<String, Double>();
    private long lastFlush = 0;
    private volatile double lastVoltage = -1;
    private long lastCanSpeedAt = 0;
    private TripEcon tripEcon;
    private SharedPreferences prefs;
    private long lastTripSaveAt = 0;
    private int fuelRateMisses = 0, mafMisses = 0, diagCount = 0;
    private volatile int lastGear = -1;
    private final double[] tirePBar = new double[4];
    private final double[] tireTDegC = new double[4];
    private final boolean[] haveTireP = new boolean[4];
    private final boolean[] haveTireT = new boolean[4];
    private final AtomicLong liveSeq = new AtomicLong(0);
    private volatile String liveText = "LiveSeq=0\n";
    // RaceBox Mini GPS (v2.2): BLE client alongside the OBDLink SPP loop.
    private RaceBoxClient raceBox;
    private volatile RaceBoxParser.Sample raceBoxSample;
    private volatile long raceBoxSampleAt = 0;
    private volatile String raceBoxName = "";
    private volatile String obdName = "";
    // WebSocket push server (v3.1.0) alongside the HTTP bridge.
    private LiveWebSocketServer wsServer;
    private volatile String httpInfo = "";
    private volatile String wsInfo = "";

    public static String obdDeviceName() {
        CollectorService s = instance;
        return s == null || s.obdName == null ? "" : s.obdName;
    }

    public static String raceBoxDeviceName() {
        CollectorService s = instance;
        if (s == null) return "";
        if (s.raceBoxName != null && !s.raceBoxName.trim().isEmpty()) {
            return s.raceBoxName.trim();
        }
        return s.raceBox == null ? "" : s.raceBox.deviceName();
    }

    public static String raceBoxStatus() {
        CollectorService s = instance;
        if (s == null || s.raceBox == null) return "대기";
        RaceBoxParser.Sample g = s.raceBoxSample;
        if (s.raceBox.isConnected()) {
            return "연결됨" + (g != null ? " · 위성 " + g.sats + " · 25Hz" : "");
        }
        return "끊김";
    }

    /**
     * Rebuilds the shared live text (HTTP live.txt and WebSocket payload
     * are the same key=value body) and pushes it to WebSocket clients.
     * Called on every RaceBox sample (25 Hz), every OBD flush and every
     * TPMS poll; the WebSocket server coalesces pushes to <=60/s.
     */
    private void rebuildLiveText() {
        long age = raceBoxSampleAt == 0 ? -1
                : System.currentTimeMillis() - raceBoxSampleAt;
        Map<String, Double> obd = latestValues();
        if (lastVoltage > 0) obd.put("voltage", lastVoltage);
        liveText = TpmsBridge.formatLiveText(tirePBar, haveTireP, tireTDegC, haveTireT,
                liveSeq.incrementAndGet(), raceBoxSample,
                raceBox != null && raceBox.isConnected(), age, obd);
        LiveWebSocketServer ws = wsServer;
        if (ws != null) ws.broadcast(liveText);
    }
    private ServerSocket httpSocket;
    private Thread httpThread;
    private volatile double lastSpeedKmh = -1;
    private final java.util.Map<Integer, Long> idDecodedAt =
            new java.util.HashMap<Integer, Long>();
    private long lastStatusAt = 0;
    private final java.util.Map<String, Long> channelSeenAt =
            new java.util.HashMap<String, Long>();

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        tripEcon = new TripEcon(prefs.getFloat("tripKm", 0), prefs.getFloat("fuelUsedL", 0));
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "metersbox:collector");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopCollector();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        // Must go foreground promptly after startForegroundService().
        startForeground(NOTIF_ID, buildNotification());
        String address = intent != null ? intent.getStringExtra(EXTRA_ADDRESS) : null;
        if (!running.get() && address != null) {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter != null) startCollector(adapter.getRemoteDevice(address));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopCollector();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL_ID, "RaceLink 신호 수집", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setContentTitle("RaceLink")
                .setContentText("OBDLink · RaceBox 수신 → live.txt·웹소켓 전송 중")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void startCollector(final BluetoothDevice device) {
        try {
            String name = device.getName();
            obdName = name == null ? "" : name.trim();
        } catch (SecurityException ignored) {
            obdName = "";
        }
        running.set(true);
        if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();
        startHttp();
        startWebSocket();
        raceBox = new RaceBoxClient(this, new RaceBoxClient.Listener() {
            @Override public void onRaceBoxSample(RaceBoxParser.Sample sample, String name) {
                raceBoxSample = sample;
                raceBoxSampleAt = System.currentTimeMillis();
                raceBoxName = name == null ? "" : name;
                // 25 Hz in, rebuilt and pushed per sample (v3.1.0; the
                // old ~5 Hz throttle starved the WebSocket GPS stream).
                rebuildLiveText();
            }
            @Override public void onRaceBoxState(boolean connected, String name) {
                raceBoxName = name == null ? "" : name;
                rebuildLiveText();
                notifyStatus();
            }
        });
        raceBox.start();
        worker = new Thread(new Runnable() {
            @Override public void run() { collectorLoop(device); }
        }, "racelink-collector");
        worker.start();
        notifyStatus();
    }

    private void stopCollector() {
        running.set(false);
        if (raceBox != null) { raceBox.stop(); raceBox = null; }
        stopWebSocket();
        stopHttp();
        BluetoothSocket s = activeSocket;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
        if (worker != null) worker.interrupt();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        saveTrip(true);
        status = "중지됨";
        notifyStatus();
    }

    private void setStatus(String s) {
        status = s;
        notifyStatus();
    }

    private void notifyStatus() {
        Listener l = listener;
        if (l != null) l.onStatus(status, bridgeInfo, running.get());
    }

    private void collectorLoop(BluetoothDevice device) {
        while (running.get()) {
            BluetoothSocket socket = null;
            try {
                setStatus("연결 중: " + device.getAddress());
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter != null) {
                    try { adapter.cancelDiscovery(); } catch (SecurityException ignored) { }
                }
                socket = connectSocket(device);
                activeSocket = socket;
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();
                initElm(in, out);
                setStatus("연결됨 - 수집 중");
                canLoop(in, out);
            } catch (Exception e) {
                if (running.get()) setStatus("오류: " + e.getMessage() + " (3초 후 재연결)");
            } finally {
                activeSocket = null;
                if (socket != null) {
                    try { socket.close(); } catch (IOException ignored) { }
                }
            }
            if (running.get()) {
                try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
            }
        }
    }

    /** Secure SPP first, then insecure SPP, then raw RFCOMM channel 1 (OBDLink quirks, as in bridge/). */
    private BluetoothSocket connectSocket(BluetoothDevice device) throws IOException {
        IOException last = null;
        for (int method = 0; method < 3; method++) {
            BluetoothSocket socket = null;
            try {
                if (method == 0) socket = device.createRfcommSocketToServiceRecord(SPP);
                else if (method == 1) socket = device.createInsecureRfcommSocketToServiceRecord(SPP);
                else socket = (BluetoothSocket) device.getClass()
                        .getMethod("createRfcommSocket", int.class).invoke(device, 1);
                socket.connect();
                setStatus("연결됨 (방식 " + (method + 1) + ") - 초기화 중");
                return socket;
            } catch (Exception e) {
                last = e instanceof IOException ? (IOException) e : new IOException(String.valueOf(e));
                if (socket != null) {
                    try { socket.close(); } catch (IOException ignored) { }
                }
                try { Thread.sleep(1000); } catch (InterruptedException ie) { throw new IOException("interrupted"); }
            }
        }
        throw last != null ? last : new IOException("연결 실패");
    }

    private void initElm(InputStream in, OutputStream out) throws IOException {
        command(in, out, "ATZ", 8000); // reset (slow)
        command(in, out, "ATE0");     // echo off
        command(in, out, "ATL0");     // linefeeds off
        command(in, out, "ATS0");     // spaces off
        command(in, out, "ATH0");     // headers off
        command(in, out, "ATSP6");    // ISO 15765-4 CAN 11 bit / 500 kbit
        command(in, out, "ATAT1");    // adaptive timing
        command(in, out, "ATCAF1");   // auto formatting (diagnostics); monitor turns it off
        standardHeaders(in, out);
    }

    // ------------------------------------------------------------ CAN monitor

    // Fast IDs pass every burst; one slow group rotates in per burst.
    // G frames (078/079) are fast since v2.1: in a rotating slow group
    // they only arrived one burst in three and the G-FORCE page looked
    // dead in the car (2026-12-26).
    private static final int[] FAST_IDS = {0x202, 0x0FD, 0x078, 0x079};
    private static final int[][] SLOW_GROUPS = {
            {0x082, 0x215},          // steer, wheel speeds
            {0x09E, 0x420, 0x4FA},   // fuel, coolant/ambient, intake air
    };
    private final FuelLevel fuelLevel = new FuelLevel();
    private final GForce gForce = new GForce();

    /** Raw-frame printing for STM; set once per canLoop entry / after diagnostics. */
    private void setupMonitorBase(InputStream in, OutputStream out) throws IOException {
        command(in, out, "ATH1");     // headers on: lines are "<id><data hex>"
        command(in, out, "ATCAF0");   // raw CAN: do not strip a PCI byte that is not there
        command(in, out, "STCMM0");   // silent monitoring: no ACKs of our own
    }

    /**
     * Pass filters for one burst: fast IDs + one slow group. Returns false
     * if the adapter rejects the ST filter commands (caller falls back).
     * On OUT OF MEMORY, retries with grouped pattern/mask filters.
     */
    private boolean setupBurstFilters(InputStream in, OutputStream out, int group)
            throws IOException {
        String r = command(in, out, "STFAC"); // clear all filters
        if (!r.contains("OK")) return false;
        java.util.List<Integer> ids = new java.util.ArrayList<Integer>();
        for (int id : FAST_IDS) ids.add(id);
        for (int id : SLOW_GROUPS[group]) ids.add(id);
        for (int id : ids) {
            r = command(in, out, String.format(Locale.US, "STFPA %03X,7FF", id));
            if (r.contains("OUT OF MEMORY")) {
                command(in, out, "STFAC");
                String[][] groups = {{"000", "700"}, {"160", "7F8"}, {"200", "700"}, {"400", "700"}};
                for (String[] g : groups) {
                    r = command(in, out, "STFPA " + g[0] + "," + g[1]);
                    if (!r.contains("OK")) return false;
                }
                return true;
            }
            if (!r.contains("OK")) return false;
        }
        return true;
    }

    /** Back to diagnostic formatting/filtering for mode-01 and TPMS queries. */
    private void setupDiagnostics(InputStream in, OutputStream out) throws IOException {
        command(in, out, "ATCAF1");
        command(in, out, "ATH0");
        command(in, out, "STFA");     // automatic filtering from the header again
        standardHeaders(in, out);
    }

    private void canLoop(InputStream in, OutputStream out) throws IOException {
        int emptyBursts = 0;
        int group = 0;
        int cycle = 0;
        long burstMs = 500;
        setupMonitorBase(in, out);
        while (running.get()) {
            if (!setupBurstFilters(in, out, group)) {
                setStatus("CAN 필터 불가 - OBD 폴링으로 전환");
                setupDiagnostics(in, out);
                pollLoop(in, out);
                return;
            }
            group = (group + 1) % SLOW_GROUPS.length;
            boolean[] bufferFull = new boolean[1];
            int frames = monitorBurst(in, out, burstMs, bufferFull);
            if (!running.get()) return;
            // Adapt: a full buffer means the stream still outruns Bluetooth.
            if (bufferFull[0]) burstMs = Math.max(200, burstMs / 2);
            else if (burstMs < 500) burstMs = Math.min(500, burstMs + 100);
            if (frames == 0) {
                if (++emptyBursts >= 30) { // ~15 s of silence, not 3 long bursts
                    setStatus("CAN 프레임 없음 - OBD 폴링으로 전환");
                    setupDiagnostics(in, out);
                    pollLoop(in, out);
                    return;
                }
            } else {
                emptyBursts = 0;
            }
            // One diagnostic task every ~10 bursts (~5 s); gauges keep the
            // fast IDs in between instead of freezing for a whole phase.
            if (++cycle % 10 == 0) {
                setupDiagnostics(in, out);
                diagnosticTask(in, out, cycle / 10);
                if (!running.get()) return;
                setupMonitorBase(in, out);
            }
            long now = System.currentTimeMillis();
            if (now - lastStatusAt > 2000) {
                lastStatusAt = now;
                if (lastVoltage > 0) {
                    String g = Double.isNaN(gForce.lastLong()) ? ""
                            : String.format(Locale.US, " · G %.2f/%.2f",
                                    gForce.lastLat(), gForce.lastLong());
                    setStatus(String.format(Locale.US, "CAN 수집 중 · %.1fV · 트립 %.1fkm%s",
                            lastVoltage, tripEcon.tripKm(), g));
                } else {
                    setStatus("CAN 수집 중");
                }
            }
        }
    }

    /**
     * One STM burst. Lines are "<3-hex id><data hex>" (ATH1, ATS0). Reads in
     * chunks (byte-at-a-time could not drain the adapter), decodes at most
     * one frame per ID per 30/80 ms, flushes every 50 ms. Stops by sending
     * a single character and waiting for the prompt, per the OBDLink FRPM.
     * BUFFER FULL ends the burst early and is reported via bufferFull[0]
     * so the caller can shorten the next burst; no diagnostic phase runs.
     * Returns the number of decoded frames.
     */
    private int monitorBurst(InputStream in, OutputStream out, long durationMs,
                             boolean[] bufferFull) throws IOException {
        out.write("STM\r".getBytes("US-ASCII"));
        out.flush();
        int frames = 0;
        long deadline = System.currentTimeMillis() + durationMs;
        StringBuilder line = new StringBuilder();
        byte[] chunk = new byte[8192];
        while (running.get() && System.currentTimeMillis() < deadline && !bufferFull[0]) {
            if (in.available() == 0) {
                try { Thread.sleep(2); } catch (InterruptedException e) { throw new IOException("interrupted"); }
                continue;
            }
            int n = in.read(chunk);
            if (n < 0) throw new IOException("Bluetooth 연결 끊김");
            for (int i = 0; i < n; i++) {
                char b = (char) chunk[i];
                if (b == '\r' || b == '\n') {
                    if (line.length() > 0) {
                        String s = line.toString().trim();
                        line.setLength(0);
                        if (s.contains("BUFFER FULL")) bufferFull[0] = true;
                        else if (handleCanLine(s)) frames++;
                    }
                } else if (b != '>') {
                    line.append(b);
                }
            }
            flush(false);
        }
        // Stop monitoring: any single character, then wait for the prompt,
        // still decoding whatever frames were already in flight.
        out.write('x');
        out.flush();
        long stopDeadline = System.currentTimeMillis() + 1000;
        while (System.currentTimeMillis() < stopDeadline) {
            if (in.available() == 0) {
                try { Thread.sleep(2); } catch (InterruptedException e) { throw new IOException("interrupted"); }
                continue;
            }
            int n = in.read(chunk);
            if (n < 0) throw new IOException("Bluetooth 연결 끊김");
            boolean prompt = false;
            for (int i = 0; i < n; i++) {
                char b = (char) chunk[i];
                if (b == '>') { prompt = true; break; }
                if (b == '\r' || b == '\n') {
                    if (line.length() > 0) {
                        if (handleCanLine(line.toString().trim())) frames++;
                        line.setLength(0);
                    }
                } else {
                    line.append(b);
                }
            }
            if (prompt) break;
        }
        flush(true);
        return frames;
    }

    /** Parses one monitor line; true if it was a known DBC frame. */
    private boolean handleCanLine(String s) {
        if (s.length() < 5 || (s.length() % 2) == 0) return false; // 3 id + even data hex
        int id;
        try {
            id = Integer.parseInt(s.substring(0, 3), 16);
        } catch (NumberFormatException e) {
            return false; // STOPPED, <DATA ERROR, etc.
        }
        // Decimate before the hex parse: fast IDs 30 ms, slow IDs 80 ms.
        // The pending map only keeps the latest value anyway; parsing every
        // 50-100 Hz frame just starves the Bluetooth drain.
        long nowMs = System.currentTimeMillis();
        Long lastAt = idDecodedAt.get(id);
        long minGap = (id == 0x202 || id == 0x0FD || id == 0x078 || id == 0x079) ? 30 : 80;
        if (lastAt != null && nowMs - lastAt < minGap) return true;
        idDecodedAt.put(id, nowMs);
        byte[] data;
        try {
            data = new byte[(s.length() - 3) / 2];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) Integer.parseInt(s.substring(3 + i * 2, 5 + i * 2), 16);
            }
        } catch (NumberFormatException e) {
            return false;
        }
        java.util.Map<String, Double> values = new LinkedHashMap<String, Double>();
        if (!CanDecoder.decode(id, data, values)) return false;
        long now = System.currentTimeMillis();
        double wheelSum = 0;
        int wheelCount = 0;
        for (java.util.Map.Entry<String, Double> e : values.entrySet()) {
            String key = e.getKey();
            if (key.startsWith("wheel")) {
                wheelSum += e.getValue();
                wheelCount++;
            } else {
                put(key, e.getValue());
                channelSeenAt.put(key, now);
                if (key.equals("speed")) lastCanSpeedAt = now;
            }
        }
        // Wheel-speed average only if the PCM speed frame has gone quiet.
        if (wheelCount == 4 && now - lastCanSpeedAt > 1000) {
            put("speed", Math.max(0, wheelSum / 4.0));
        }
        return true;
    }

    private boolean stale(String channel, long ms) {
        Long at = channelSeenAt.get(channel);
        return at == null || System.currentTimeMillis() - at > ms;
    }

    /**
     * One diagnostic task per call (round-robin by seq), so a TPMS sweep or
     * a NO DATA timeout never freezes the gauges for a whole phase.
     * TPMS runs every 3rd task (~15 s); stale-CAN fallbacks ride along.
     */
    private void diagnosticTask(InputStream in, OutputStream out, int seq) throws IOException {
        diagCount++;
        switch (seq % 3) {
            case 0: {
                Integer load = mode01(in, out, 0x04, 1);
                if (load != null) put("load", load * 100.0 / 255.0);
                pollFuelRate(in, out);
                break;
            }
            case 1: {
                Integer volts = mode01(in, out, 0x42, 2);
                if (volts != null) lastVoltage = volts / 1000.0;
                if (stale("coolant", 10000)) {
                    Integer v = mode01(in, out, 0x05, 1);
                    if (v != null) put("coolant", v - 40);
                }
                if (stale("iat", 10000)) {
                    Integer v = mode01(in, out, 0x0F, 1);
                    if (v != null) put("iat", v - 40);
                }
                if (stale("fuel", 10000)) {
                    Integer v = mode01(in, out, 0x2F, 1);
                    if (v != null) put("fuel", v * 100.0 / 255.0);
                }
                if (stale("outside", 10000)) {
                    Integer v = mode01(in, out, 0x46, 1);
                    if (v != null) put("outside", v - 40);
                }
                break;
            }
            default:
                pollTpms(in, out);
                break;
        }
        flush(true);
    }

    /** Functional OBD-II requests; ATAR clears any receive-address filter (ELM327/STN). */
    private void standardHeaders(InputStream in, OutputStream out) throws IOException {
        command(in, out, "ATSH7DF");
        command(in, out, "ATAR");
    }

    private void pollLoop(InputStream in, OutputStream out) throws IOException {
        long nextMedium = 0, nextSlow = 0;
        int rpmMisses = 0;
        while (running.get()) {
            // Fast loop: as fast as the adapter answers.
            Integer rpm = mode01(in, out, 0x0C, 2);
            if (rpm != null) { put("rpm", rpm / 4.0); rpmMisses = 0; }
            else if (++rpmMisses > 30) throw new IOException("OBD 응답 없음");
            Integer speed = mode01(in, out, 0x0D, 1);
            if (speed != null) put("speed", speed);
            Integer throttle = mode01(in, out, 0x11, 1);
            if (throttle != null) put("throttle", throttle * 100.0 / 255.0);

            long now = System.currentTimeMillis();
            if (now >= nextMedium) {
                nextMedium = now + 1000;
                Integer load = mode01(in, out, 0x04, 1);
                if (load != null) put("load", load * 100.0 / 255.0);
                Integer coolant = mode01(in, out, 0x05, 1);
                if (coolant != null) put("coolant", coolant - 40);
                Integer iat = mode01(in, out, 0x0F, 1);
                if (iat != null) put("iat", iat - 40);
                diagCount++;
                pollFuelRate(in, out);
            }
            if (now >= nextSlow) {
                nextSlow = now + 5000;
                Integer fuel = mode01(in, out, 0x2F, 1);
                if (fuel != null) put("fuel", fuel * 100.0 / 255.0);
                Integer ambient = mode01(in, out, 0x46, 1);
                if (ambient != null) put("outside", ambient - 40);
                Integer volts = mode01(in, out, 0x42, 2);
                if (volts != null) lastVoltage = volts / 1000.0;
                pollTpms(in, out);
                if (lastVoltage > 0) {
                    setStatus(String.format(Locale.US, "수집 중 · %.1fV", lastVoltage));
                }
            }
            flush(false);
        }
    }

    /**
     * Instantaneous fuel rate for TripEcon: PID 015E (raw x 0.05 L/h) if the
     * car supports it, else MAF 0110 (raw x 0.01 g/s) converted at AFR 14.7.
     * Unsupported PIDs are retried only every 10th diagnostic phase so a
     * NO DATA timeout does not slow every cycle; if neither answers, econ
     * is simply not fed.
     */
    private void pollFuelRate(InputStream in, OutputStream out) throws IOException {
        long now = System.currentTimeMillis();
        if (fuelRateMisses < 3 || diagCount % 10 == 0) {
            Integer raw = mode01(in, out, 0x5E, 2);
            if (raw != null) {
                fuelRateMisses = 0;
                tripEcon.onFuelRate(raw * 0.05, now);
                return;
            }
            fuelRateMisses++;
        }
        if (mafMisses < 3 || diagCount % 10 == 0) {
            Integer raw = mode01(in, out, 0x10, 2);
            if (raw != null) {
                mafMisses = 0;
                tripEcon.onFuelRate(TripEcon.mafToLitresPerHour(raw * 0.01), now);
                return;
            }
            mafMisses++;
        }
    }

    private void pollTpms(InputStream in, OutputStream out) throws IOException {
        command(in, out, "ATSH720");  // request header: instrument cluster
        command(in, out, "ATCRA728"); // receive filter: cluster replies
        try {
            for (int pid : TPMS_PIDS) {
                String resp = command(in, out, String.format(Locale.US, "22%04X", pid));
                Integer raw = parseService22(resp, pid);
                if (raw == null) continue;
                if (pid <= 0x2A08) {
                    double bar = raw * 0.01373;
                    tirePBar[pid - 0x2A05] = bar;
                    haveTireP[pid - 0x2A05] = true;
                    put("tireP" + (pid - 0x2A05 + 1), bar);
                } else {
                    tireTDegC[pid - 0x2A0A] = raw - 40; // degC, provisional as in bridge/
                    haveTireT[pid - 0x2A0A] = true;
                    put("tireT" + (pid - 0x2A0A + 1), raw - 40);
                }
            }
        } finally {
            standardHeaders(in, out);
        }
        rebuildLiveText();
        flush(true);
    }

    /** Mode 01 request; returns the data bytes as one big-endian integer, or null on NO DATA. */
    private Integer mode01(InputStream in, OutputStream out, int pid, int bytes) throws IOException {
        String resp = command(in, out, String.format(Locale.US, "01%02X", pid));
        return parseMode01(resp, pid, bytes);
    }

    static Integer parseMode01(String resp, int pid, int bytes) {
        if (resp == null) return null;
        String hex = resp.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);
        String want = String.format(Locale.US, "41%02X", pid);
        int at = hex.indexOf(want);
        if (at < 0 || at + want.length() + bytes * 2 > hex.length()) return null;
        try {
            return Integer.parseInt(hex.substring(at + want.length(), at + want.length() + bytes * 2), 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Finds "62 2Axx <byte>" (spaces already off) in an ELM response; null if absent/negative. */
    static Integer parseService22(String resp, int pid) {
        if (resp == null) return null;
        String hex = resp.replaceAll("[^0-9A-Fa-f]", "").toUpperCase(Locale.US);
        String want = String.format(Locale.US, "62%04X", pid);
        int at = hex.indexOf(want);
        if (at < 0 || at + want.length() + 2 > hex.length()) return null;
        try {
            return Integer.parseInt(hex.substring(at + want.length(), at + want.length() + 2), 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Sends one ELM command and reads until the '>' prompt. */
    private String command(InputStream in, OutputStream out, String cmd) throws IOException {
        return command(in, out, cmd, 4000);
    }

    private String command(InputStream in, OutputStream out, String cmd, long timeoutMs) throws IOException {
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder sb = new StringBuilder();
        long deadline = System.currentTimeMillis() + timeoutMs;
        byte[] chunk = new byte[4096];
        while (System.currentTimeMillis() < deadline) {
            if (in.available() == 0) {
                try { Thread.sleep(2); } catch (InterruptedException e) { throw new IOException("interrupted"); }
                continue;
            }
            int n = in.read(chunk);
            if (n < 0) throw new IOException("Bluetooth 연결 끊김");
            for (int i = 0; i < n; i++) {
                char b = (char) chunk[i];
                if (b == '>') return sb.toString();
                sb.append(b);
            }
        }
        throw new IOException(cmd + " 응답 시간 초과");
    }

    // ------------------------------------------------------------------ WebView feed

    private void put(String key, double value) {
        long now = System.currentTimeMillis();
        // Fuel level: 5-minute average, not the sloshing raw value (v2.1).
        if (key.equals("fuel")) {
            double shown = fuelLevel.sample(value, now);
            if (!Double.isNaN(shown)) {
                synchronized (pending) { pending.put(key, shown); }
            }
            return;
        }
        // G-force: stationary zero-offset learning (v2.1, see GForce).
        if (key.equals("gLat")) value = gForce.onCanLat(value, lastSpeedKmh, now);
        else if (key.equals("gLong")) value = gForce.onCanLong(value, lastSpeedKmh, now);
        synchronized (pending) { pending.put(key, value); }
        if (key.equals("speed")) {
            lastSpeedKmh = value;
            tripEcon.onSpeed(value, now);
            feedClutch();
            // Fallback gLong from the speed derivative if CAN G is stale.
            double fb = gForce.onSpeed(value, now);
            if (!Double.isNaN(fb)) {
                synchronized (pending) { pending.put("gLong", fb); }
            }
        } else if (key.equals("gear")) {
            lastGear = (int) Math.round(value);
            feedClutch();
        } else if (key.equals("yaw")) {
            // Fallback gLat from speed x yaw if CAN G is stale.
            double fb = gForce.onYaw(value, lastSpeedKmh, now);
            if (!Double.isNaN(fb)) {
                synchronized (pending) { pending.put("gLat", fb); }
            }
        }
    }

    /** Inferred clutch: neutral while moving. Only fed once CAN gear is known. */
    private void feedClutch() {
        if (lastGear < 0) return;
        double clutch = (lastGear == 0 && lastSpeedKmh > 5) ? 1 : 0;
        synchronized (pending) { pending.put("clutch", clutch); }
    }

    private void feedTripEcon() {
        synchronized (pending) {
            pending.put("trip", tripEcon.tripKm());
            double econ = tripEcon.econLPer100km();
            if (!Double.isNaN(econ)) pending.put("econ", econ);
        }
    }

    private void saveTrip(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastTripSaveAt < 5000) return;
        lastTripSaveAt = now;
        prefs.edit()
                .putFloat("tripKm", (float) tripEcon.tripKm())
                .putFloat("fuelUsedL", (float) tripEcon.fuelUsedL())
                .apply();
    }

    /** Hands accumulated channels to the bound Activity (if any), at most
     *  every 50 ms unless forced. Values also land in `latest` so a
     *  re-opened Activity immediately shows current readings. */
    private void flush(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastFlush < 50) return;
        feedTripEcon();
        saveTrip(false);
        final Map<String, Double> snapshot;
        synchronized (pending) {
            if (pending.isEmpty()) return;
            snapshot = new LinkedHashMap<String, Double>(pending);
            pending.clear();
        }
        synchronized (latest) { latest.putAll(snapshot); }
        lastFlush = now;
        Listener l = listener;
        if (l != null) l.onValues(snapshot);
        // OBD/CAN update: refresh the live text and push it (v3.1.0).
        rebuildLiveText();
    }

    // ------------------------------------------------------------------ TPMS bridge HTTP

    private void startHttp() {
        if (httpThread != null && httpThread.isAlive()) return;
        httpThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    httpSocket = new ServerSocket(HTTP_PORT);
                    httpInfo = "브리지 " + localIps() + ":" + HTTP_PORT
                            + " live.txt \u2192 CMU";
                    updateBridgeInfo();
                    while (running.get()) {
                        final Socket client = httpSocket.accept();
                        new Thread(new Runnable() {
                            @Override public void run() { serve(client); }
                        }).start();
                    }
                } catch (IOException e) {
                    // Port in use (e.g. old bridge app still running): gauges
                    // keep working, only the CMU bridge feed is unavailable.
                    if (running.get()) {
                        httpInfo = "브리지 포트 " + HTTP_PORT + " 사용 중";
                        updateBridgeInfo();
                    }
                }
            }
        }, "tpms-bridge-http");
        httpThread.start();
    }

    private void stopHttp() {
        httpInfo = "";
        updateBridgeInfo();
        if (httpSocket != null) {
            try { httpSocket.close(); } catch (IOException ignored) { }
            httpSocket = null;
        }
    }

    // -------------------------------------------------- WebSocket push (v3.1.0)

    private void startWebSocket() {
        if (wsServer != null && wsServer.isRunning()) return;
        LiveWebSocketServer server = new LiveWebSocketServer(WS_PORT,
                new LiveWebSocketServer.PayloadSupplier() {
                    @Override public String get() { return liveText; }
                },
                new LiveWebSocketServer.Listener() {
                    @Override public void onClientsChanged(int clients) {
                        wsInfo = wsAddress() + " · WS 클라이언트 " + clients;
                        updateBridgeInfo();
                    }
                });
        try {
            server.start();
            wsServer = server;
            wsInfo = wsAddress() + " · WS 클라이언트 0";
        } catch (IOException e) {
            // Port in use: HTTP bridge and gauges keep working.
            wsServer = null;
            wsInfo = "웹소켓 포트 " + WS_PORT + " 사용 중";
        }
        updateBridgeInfo();
    }

    private void stopWebSocket() {
        LiveWebSocketServer server = wsServer;
        wsServer = null;
        if (server != null) server.stop();
        wsInfo = "";
        updateBridgeInfo();
    }

    private String wsAddress() {
        List<String> ips = localIpList();
        return "ws://" + (ips.isEmpty() ? "(IP 없음)" : ips.get(0))
                + ":" + WS_PORT + "/live";
    }

    /** Status-screen 전송 card text: HTTP line, then WebSocket line. */
    private void updateBridgeInfo() {
        StringBuilder sb = new StringBuilder();
        if (!httpInfo.isEmpty()) sb.append(httpInfo);
        if (!wsInfo.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(wsInfo);
        }
        bridgeInfo = sb.toString();
        notifyStatus();
    }

    private void serve(Socket client) {
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(client.getInputStream(), "US-ASCII"));
            String line = reader.readLine();
            String path = "/";
            if (line != null) {
                String[] parts = line.split(" ");
                if (parts.length >= 2) path = parts[1];
            }
            String body = path.startsWith("/live.txt") ? liveText
                    : "RaceLink live bridge\n" + status + "\n\n" + liveText;
            byte[] bytes = body.getBytes("UTF-8");
            OutputStream out = client.getOutputStream();
            String head = "HTTP/1.0 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\n"
                    + "Content-Length: " + bytes.length + "\r\nCache-Control: no-store\r\n\r\n";
            out.write(head.getBytes("US-ASCII"));
            out.write(bytes);
            out.flush();
        } catch (IOException ignored) {
        } finally {
            try { client.close(); } catch (IOException ignored) { }
        }
    }

    private List<String> localIpList() {
        List<String> ips = new ArrayList<String>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) ips.add(addr.getHostAddress());
                }
            }
        } catch (Exception ignored) { }
        return ips;
    }

    private String localIps() {
        List<String> ips = localIpList();
        return ips.isEmpty() ? "(IP 없음)" : ips.toString();
    }

}
