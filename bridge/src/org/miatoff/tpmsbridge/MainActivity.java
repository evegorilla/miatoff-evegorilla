package org.miatoff.tpmsbridge;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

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
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * CPDAY10 bridge: OBDLink MX+ (Bluetooth SPP) -> tire pressure/temperature ->
 * HTTP Field=value lines for the MiatOff collector on the CMU.
 *
 * ND instrument cluster (CAN 720, replies 728) service 0x22 identifiers:
 *   2A05-2A08  tire pressure sensors 1-4, 1 byte, psi = raw * 0.19914 (raw unit ~0.1373 kPa; verified in car 2026-12-19, showed 2.36 bar with old scale)
 *   2A0A-2A0D  tire temperature sensors 1-4, 1 byte, degC = raw - 40 (provisional)
 * Sensor-to-wheel mapping is unverified; see bridge/README.md.
 */
public class MainActivity extends Activity {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final int HTTP_PORT = 8765;
    private static final int[] PIDS = {0x2A05, 0x2A06, 0x2A07, 0x2A08, 0x2A0A, 0x2A0B, 0x2A0C, 0x2A0D};

    private Spinner deviceSpinner;
    private Button startButton;
    private TextView statusView;
    private TextView valuesView;
    private TextView ipView;
    private final List<BluetoothDevice> devices = new ArrayList<BluetoothDevice>();

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong liveSeq = new AtomicLong(0);
    private volatile String liveText = "LiveSeq=0\n";
    private volatile String status = "중지됨";
    private Thread worker;
    private Thread httpThread;
    private ServerSocket httpSocket;
    private PowerManager.WakeLock wakeLock;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("MiatOff TPMS Bridge");
        title.setTextSize(22);
        root.addView(title);

        deviceSpinner = new Spinner(this);
        root.addView(deviceSpinner);

        startButton = new Button(this);
        startButton.setText("시작");
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (running.get()) stopBridge(); else startBridge();
            }
        });
        root.addView(startButton);

        statusView = new TextView(this);
        statusView.setTextSize(16);
        root.addView(statusView);

        valuesView = new TextView(this);
        valuesView.setTextSize(18);
        valuesView.setTypeface(android.graphics.Typeface.MONOSPACE);
        root.addView(valuesView);

        ipView = new TextView(this);
        ipView.setTextSize(14);
        root.addView(ipView);

        setContentView(root);
        requestBluetoothPermission();
        refreshDevices();
        updateUi();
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
        // Preselect the OBDLink if present.
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).toUpperCase(Locale.US).contains("OBDLINK")) {
                deviceSpinner.setSelection(i);
                break;
            }
        }
    }

    private void startBridge() {
        int idx = deviceSpinner.getSelectedItemPosition();
        if (idx < 0 || idx >= devices.size()) {
            status = "기기를 먼저 선택하세요";
            updateUi();
            return;
        }
        final BluetoothDevice device = devices.get(idx);
        running.set(true);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "miatoff:tpms");
        wakeLock.acquire();
        startHttp();
        worker = new Thread(new Runnable() {
            @Override public void run() { bridgeLoop(device); }
        }, "tpms-bridge");
        worker.start();
        updateUi();
    }

    private void stopBridge() {
        running.set(false);
        if (worker != null) worker.interrupt();
        stopHttp();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        status = "중지됨";
        updateUi();
    }

    @Override
    protected void onDestroy() {
        stopBridge();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ OBDLink side

    private void bridgeLoop(BluetoothDevice device) {
        while (running.get()) {
            BluetoothSocket socket = null;
            try {
                setStatus("연결 중: " + device.getAddress());
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter != null) {
                    try { adapter.cancelDiscovery(); } catch (SecurityException ignored) { }
                }
                socket = connectSocket(device);
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();
                initElm(in, out);
                setStatus("연결됨 - 폴링 중");
                while (running.get()) {
                    pollOnce(in, out);
                    Thread.sleep(2000);
                }
            } catch (Exception e) {
                if (running.get()) setStatus("오류: " + e.getMessage() + " (3초 후 재연결)");
            } finally {
                if (socket != null) {
                    try { socket.close(); } catch (IOException ignored) { }
                }
            }
            if (running.get()) {
                try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
            }
        }
    }

    /** Secure SPP first, then insecure SPP, then raw RFCOMM channel 1 (OBDLink quirks). */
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
        command(in, out, "ATSH720");  // request header: instrument cluster
        command(in, out, "ATCRA728"); // receive filter: cluster replies
        command(in, out, "ATAT1");    // adaptive timing
    }

    private void pollOnce(InputStream in, OutputStream out) throws IOException {
        double[] pressure = new double[4];
        double[] temp = new double[4];
        boolean[] haveP = new boolean[4];
        boolean[] haveT = new boolean[4];
        for (int pid : PIDS) {
            String resp = command(in, out, String.format(Locale.US, "22%04X", pid));
            Integer raw = parsePidResponse(resp, pid);
            if (raw == null) continue;
            if (pid >= 0x2A05 && pid <= 0x2A08) {
                pressure[pid - 0x2A05] = raw * 0.19914; // psi
                haveP[pid - 0x2A05] = true;
            } else {
                temp[pid - 0x2A0A] = raw - 40;   // provisional scaling, verify in car
                haveT[pid - 0x2A0A] = true;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (haveP[i]) sb.append(String.format(Locale.US, "TireP%d=%.2f\n", i + 1, pressure[i]));
            if (haveT[i]) sb.append(String.format(Locale.US, "TireT%d=%.0f\n", i + 1, temp[i]));
        }
        sb.append("LiveSeq=").append(liveSeq.incrementAndGet()).append('\n');
        liveText = sb.toString();
        final String shown = sb.toString();
        runOnUiThread(new Runnable() {
            @Override public void run() { valuesView.setText(shown); }
        });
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
        int b;
        while (System.currentTimeMillis() < deadline) {
            if (in.available() == 0) {
                try { Thread.sleep(20); } catch (InterruptedException e) { throw new IOException("interrupted"); }
                continue;
            }
            b = in.read();
            if (b < 0) throw new IOException("Bluetooth 연결 끊김");
            if (b == '>') break;
            sb.append((char) b);
        }
        return sb.toString();
    }

    /** Finds "62 2Axx <byte>" (spaces already off) in an ELM response; null if absent/negative. */
    static Integer parsePidResponse(String resp, int pid) {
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

    // ------------------------------------------------------------------ HTTP side

    private void startHttp() {
        httpThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    httpSocket = new ServerSocket(HTTP_PORT);
                    while (running.get()) {
                        final Socket client = httpSocket.accept();
                        new Thread(new Runnable() {
                            @Override public void run() { serve(client); }
                        }).start();
                    }
                } catch (IOException e) {
                    if (running.get()) setStatus("HTTP 오류: " + e.getMessage());
                }
            }
        }, "tpms-http");
        httpThread.start();
    }

    private void stopHttp() {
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
                    : "MiatOff TPMS Bridge\n" + status + "\n\n" + liveText;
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

    // ------------------------------------------------------------------ UI helpers

    private void setStatus(final String s) {
        status = s;
        runOnUiThread(new Runnable() {
            @Override public void run() { updateUi(); }
        });
    }

    private void updateUi() {
        statusView.setText("상태: " + status);
        startButton.setText(running.get() ? "중지" : "시작");
        ipView.setText("CMU 컬렉터 주소: http://<이 폰 IP>:" + HTTP_PORT + "/live.txt\n현재 IP: " + localIps());
    }

    private String localIps() {
        List<String> ips = new ArrayList<String>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) ips.add(ni.getName() + " " + addr.getHostAddress());
                }
            }
        } catch (Exception ignored) { }
        return ips.isEmpty() ? "(없음 - 핫스팟/Wi-Fi 켜기)" : ips.toString();
    }
}
