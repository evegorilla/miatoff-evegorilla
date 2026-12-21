package org.miatoff.metersbox;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InputStream;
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
 * MiatOff Meters for an Android CarPlay AI box: the meters/ WebView UI plus an
 * Android equivalent of the CMU collector. The CMU collector reads Mazda
 * D-Bus/smdb, which does not exist here, so this app listens to the HS-CAN
 * broadcast frames the car already sends, via an OBDLink MX+ over Bluetooth
 * SPP, decoded per MX5ND_6thGenMazda_HSCAN.dbc (CAN_DBC_6thGenMazda by
 * berumiya 990S labo, CC-BY 4.0; see CanDecoder.java):
 *
 *   Monitor bursts (v1.7, short): all 10 DBC IDs at once overflowed the
 *     adapter buffer over Bluetooth (BUFFER FULL) and the diagnostic phase
 *     after every burst froze the gauges for seconds. Now each ~500 ms
 *     burst passes only the fast IDs (202 rpm/speed/throttle, 0FD gear)
 *     plus one rotating slow group (078/079 g+brake+yaw, 082/215 steer+
 *     wheels, 09E/420/4FA fuel+temps; 167 is redundant with 202 throttle),
 *     reads in 8 KB chunks, and decodes at most one frame per ID per
 *     30 ms (fast) / 80 ms (slow). Diagnostics (load 0104, voltage 0142
 *     status-only, fuel rate, TPMS 720/728, stale-CAN mode-01 fallbacks)
 *     run one task at a time every ~10 bursts, not after every burst.
 *   If three monitor bursts in a row see no frames at all (filters/monitor
 *     unsupported, or bus asleep), falls back to the v1.0 mode-01 polling
 *     loop until reconnect.
 *
 * Values go to the page as canonical channel keys via MeterData.ingest():
 * speed km/h, rpm, throttle/load/fuel %, temperatures degC, gear from CAN.
 *
 * Trip/econ/clutch (v1.2): the CMU channels (PID_Drv1Dstnc_curr,
 * Drv1AvlFuelE, DR_ClutchSW) are smdb fields with no CAN ID in the DBC, so
 * they are computed here (TripEcon.java): trip integrates speed and is
 * persisted in SharedPreferences (long-press the reset button in the top
 * bar to zero trip+econ); econ averages fuel used (PID 015E fuel rate, or
 * MAF 0110 estimate) over trip distance. Clutch is inferred as
 * gear==neutral while moving; app.js derivedGear() returns the reported
 * CAN gear before consulting clutch, so this cannot break gear display,
 * it only ambers the gear-box border. The DBC Clutch_Related signal
 * (0x165, 22|7) is undecoded, so it is not used.
 *
 * TPMS bridge (v1.6): while the collector runs, an HTTP server on port
 * 8765 serves /live.txt (TireP1-4 in bar, TireT1-4 degC, LiveSeq last)
 * for the CMU collector, so the separate bridge/ app is not needed.
 * NOTE: TireP is bar here; bridge v1.3 served psi, which the CMU
 * built-in TIRES page then multiplied by 14.5038 again (~493 psi bug).
 *
 * Tire pressure channel unit is bar (meters/js/data.js, simulator 2.31;
 * built-in TIRES page formats bar * 14.5038 as psi). Raw TPMS byte is
 * ~0.1373 kPa, so bar = raw * 0.01373. The custom pages expect psi in the
 * same channel; build.sh patches the bundled copy of meters/js/custom.js
 * to convert bar -> psi there, so both page families read correctly.
 */
public class MainActivity extends Activity {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int HTTP_PORT = 8765;
    private static final int[] TPMS_PIDS = {0x2A05, 0x2A06, 0x2A07, 0x2A08, 0x2A0A, 0x2A0B, 0x2A0C, 0x2A0D};

    private WebView webView;
    private Spinner deviceSpinner;
    private Button startButton;
    private TextView statusView;
    private final List<BluetoothDevice> devices = new ArrayList<BluetoothDevice>();

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String status = "중지됨";
    private Thread worker;
    private volatile BluetoothSocket activeSocket;

    // Latest channel values waiting for the next JS flush.
    private final Map<String, Double> pending = new LinkedHashMap<String, Double>();
    private long lastFlush = 0;
    private volatile double lastVoltage = -1;
    private long lastCanSpeedAt = 0;
    private TripEcon tripEcon;
    private SharedPreferences prefs;
    private long lastTripSaveAt = 0;
    private int fuelRateMisses = 0, mafMisses = 0, diagCount = 0;
    private volatile int lastGear = -1;
    // TPMS bridge state: latest values served at http://<box IP>:8765/live.txt
    private final double[] tirePBar = new double[4];
    private final double[] tireTDegC = new double[4];
    private final boolean[] haveTireP = new boolean[4];
    private final boolean[] haveTireT = new boolean[4];
    private final AtomicLong liveSeq = new AtomicLong(0);
    private volatile String liveText = "LiveSeq=0\n";
    private volatile String bridgeInfo = "";
    private ServerSocket httpSocket;
    private Thread httpThread;
    private volatile double lastSpeedKmh = -1;
    private final java.util.Map<Integer, Long> idDecodedAt =
            new java.util.HashMap<Integer, Long>();
    private long lastStatusAt = 0;
    private final java.util.Map<String, Long> channelSeenAt =
            new java.util.HashMap<String, Long>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        FrameLayout root = new FrameLayout(this);
        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);           // last set/page restore (localStorage)
        ws.setAllowFileAccess(true);
        ws.setUseWideViewPort(true);             // page stage is fixed 800x480
        ws.setLoadWithOverviewMode(true);
        ws.setMediaPlaybackRequiresUserGesture(false); // shift sound
        webView.setBackgroundColor(Color.BLACK);
        // src=none: data.js start() has no branch for it, so no simulator and
        // no poller runs; only this app's ingest() calls feed the gauges.
        webView.loadUrl("file:///android_asset/meters/index.html?src=none");
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xAA000000);
        int pad = (int) (6 * getResources().getDisplayMetrics().density);
        bar.setPadding(pad, pad, pad, pad);

        deviceSpinner = new Spinner(this);
        bar.addView(deviceSpinner, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        prefs = getSharedPreferences("metersbox", MODE_PRIVATE);
        tripEcon = new TripEcon(prefs.getFloat("tripKm", 0), prefs.getFloat("fuelUsedL", 0));

        startButton = new Button(this);
        startButton.setText("시작");
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (running.get()) stopCollector(); else startCollector();
            }
        });
        bar.addView(startButton);
        Button resetButton = new Button(this);
        resetButton.setText("트립리셋");
        resetButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                status = "길게 누르면 트립/연비 초기화";
                updateUi();
            }
        });
        resetButton.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                tripEcon.reset();
                saveTrip(true);
                put("trip", 0);
                flush(true);
                status = "트립/연비 초기화됨";
                updateUi();
                return true;
            }
        });
        bar.addView(resetButton);
        statusView = new TextView(this);
        statusView.setTextColor(Color.WHITE);
        statusView.setTextSize(13);
        bar.addView(statusView, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 2f));
        root.addView(bar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        setContentView(root);

        // Show the persisted trip once the page has loaded.
        webView.postDelayed(new Runnable() {
            @Override public void run() { feedTripEcon(); flush(true); }
        }, 2000);
        requestBluetoothPermission();
        refreshDevices();
        updateUi();
        // Auto-start when an OBDLink is already paired: one less tap in the car.
        if (selectedDevice() != null && hasBluetoothPermission()) startCollector();
    }

    // Back goes one page level up first (gauge -> previews -> styles, the
    // page's MiatoffMeters.back()); only at the top level does it leave the
    // activity, back to the 2077 home. Same contract as meters-app's
    // miatoffBack: a page without the API, or a failing one, never keeps
    // the back key.
    @Override
    public void onBackPressed() {
        if (webView == null) {
            super.onBackPressed();
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{return !!(window.MiatoffMeters"
                        + "&&typeof MiatoffMeters.back==='function'"
                        + "&&MiatoffMeters.back()===true);}catch(e){return false;}})()",
                new ValueCallback<String>() {
                    @Override public void onReceiveValue(String value) {
                        if (!"true".equals(value)) finish();
                    }
                });
    }

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31
                && (checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED
                || checkSelfPermission("android.permission.BLUETOOTH_SCAN") != PackageManager.PERMISSION_GRANTED)) {
            requestPermissions(new String[]{
                    "android.permission.BLUETOOTH_CONNECT",
                    "android.permission.BLUETOOTH_SCAN"}, 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshDevices();
        updateUi();
        if (!running.get() && selectedDevice() != null && hasBluetoothPermission()) startCollector();
    }

    private void refreshDevices() {
        devices.clear();
        List<String> names = new ArrayList<String>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            names.add("블루투스 없음");
        } else {
            try {
                for (BluetoothDevice d : adapter.getBondedDevices()) {
                    devices.add(d);
                    String name = d.getName();
                    names.add((name == null ? "(이름 없음)" : name) + "  " + d.getAddress());
                }
            } catch (SecurityException e) {
                names.add("블루투스 권한 필요");
            }
            if (names.isEmpty()) names.add("페어링된 기기 없음 - 설정에서 MX+ 먼저 페어링");
        }
        deviceSpinner.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, names));
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).toUpperCase(Locale.US).contains("OBDLINK")) {
                deviceSpinner.setSelection(i);
                break;
            }
        }
    }

    private BluetoothDevice selectedDevice() {
        int idx = deviceSpinner.getSelectedItemPosition();
        return (idx >= 0 && idx < devices.size()) ? devices.get(idx) : null;
    }

    private void startCollector() {
        final BluetoothDevice device = selectedDevice();
        if (device == null) {
            status = "기기를 먼저 선택하세요";
            updateUi();
            return;
        }
        running.set(true);
        startHttp();
        worker = new Thread(new Runnable() {
            @Override public void run() { collectorLoop(device); }
        }, "meters-collector");
        worker.start();
        updateUi();
    }

    private void stopCollector() {
        running.set(false);
        stopHttp();
        BluetoothSocket s = activeSocket;
        if (s != null) {
            try { s.close(); } catch (IOException ignored) { }
        }
        if (worker != null) worker.interrupt();
        status = "중지됨";
        updateUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (tripEcon != null) saveTrip(true);
    }

    @Override
    protected void onDestroy() {
        stopCollector();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ collector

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
    private static final int[] FAST_IDS = {0x202, 0x0FD};
    private static final int[][] SLOW_GROUPS = {
            {0x078, 0x079},          // gLong/brake, gLat/yaw
            {0x082, 0x215},          // steer, wheel speeds
            {0x09E, 0x420, 0x4FA},   // fuel, coolant/ambient, intake air
    };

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
                    setStatus(String.format(Locale.US, "CAN 수집 중 · %.1fV · 트립 %.1fkm", lastVoltage, tripEcon.tripKm()));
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
        long minGap = (id == 0x202 || id == 0x0FD) ? 30 : 80;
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
        liveText = TpmsBridge.formatLiveText(tirePBar, haveTireP, tireTDegC, haveTireT,
                liveSeq.incrementAndGet());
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
        synchronized (pending) { pending.put(key, value); }
        if (key.equals("speed")) {
            lastSpeedKmh = value;
            tripEcon.onSpeed(value, System.currentTimeMillis());
            feedClutch();
        } else if (key.equals("gear")) {
            lastGear = (int) Math.round(value);
            feedClutch();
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

    /** Sends accumulated channels to MeterData.ingest(), at most every 50 ms unless forced. */
    private void flush(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastFlush < 50) return;
        feedTripEcon();
        saveTrip(false);
        final String js;
        synchronized (pending) {
            if (pending.isEmpty()) return;
            StringBuilder sb = new StringBuilder("window.MeterData&&MeterData.ingest({");
            boolean first = true;
            for (Map.Entry<String, Double> e : pending.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(e.getKey()).append(':')
                        .append(String.format(Locale.US, "%.3f", e.getValue()));
            }
            sb.append("})");
            js = sb.toString();
            pending.clear();
        }
        lastFlush = now;
        runOnUiThread(new Runnable() {
            @Override public void run() { webView.evaluateJavascript(js, null); }
        });
    }

    // ------------------------------------------------------------------ TPMS bridge HTTP

    private void startHttp() {
        if (httpThread != null && httpThread.isAlive()) return;
        httpThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    httpSocket = new ServerSocket(HTTP_PORT);
                    bridgeInfo = "브리지 " + localIps() + ":" + HTTP_PORT;
                    runOnUiThread(new Runnable() {
                        @Override public void run() { updateUi(); }
                    });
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
                        bridgeInfo = "브리지 포트 " + HTTP_PORT + " 사용 중";
                        runOnUiThread(new Runnable() {
                            @Override public void run() { updateUi(); }
                        });
                    }
                }
            }
        }, "tpms-bridge-http");
        httpThread.start();
    }

    private void stopHttp() {
        bridgeInfo = "";
        if (httpSocket != null) {
            try { httpSocket.close(); } catch (IOException ignored) { }
            httpSocket = null;
        }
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
                    : "MiatOff Meters TPMS bridge\n" + status + "\n\n" + liveText;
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

    private String localIps() {
        List<String> ips = new ArrayList<String>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) ips.add(addr.getHostAddress());
                }
            }
        } catch (Exception ignored) { }
        return ips.isEmpty() ? "(IP 없음)" : ips.toString();
    }

    // ------------------------------------------------------------------ UI helpers

    private void setStatus(final String s) {
        status = s;
        runOnUiThread(new Runnable() {
            @Override public void run() { updateUi(); }
        });
    }

    private void updateUi() {
        statusView.setText("상태: " + status
                + (bridgeInfo.isEmpty() ? "" : " · " + bridgeInfo));
        startButton.setText(running.get() ? "중지" : "시작");
    }
}
