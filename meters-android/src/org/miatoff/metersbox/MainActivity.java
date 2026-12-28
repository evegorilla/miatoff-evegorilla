package org.miatoff.metersbox;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Display only (v2.0): the collector (Bluetooth CAN/OBD, trip/econ, TPMS
 * bridge HTTP) lives in CollectorService, a foreground service, so it
 * keeps running while another app (TMap etc.) is in front. This Activity
 * shows the meters/ WebView, forwards CollectorService values to
 * MeterData.ingest(), and starts/stops the service.
 */
public class MainActivity extends Activity implements CollectorService.Listener {
    private WebView webView;
    private Spinner deviceSpinner;
    private Button startButton;
    private TextView statusView;
    private final List<BluetoothDevice> devices = new ArrayList<BluetoothDevice>();
    private volatile boolean running;
    private String status = "중지됨";
    private String bridgeInfo = "";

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
        // no poller runs; only ingest() calls feed the gauges.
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

        startButton = new Button(this);
        startButton.setText("시작");
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (CollectorService.isRunning()) {
                    CollectorService.stop(MainActivity.this);
                } else {
                    startCollector();
                }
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
                if (CollectorService.isRunning()) {
                    CollectorService.resetTrip();
                } else {
                    getSharedPreferences("metersbox", MODE_PRIVATE).edit()
                            .putFloat("tripKm", 0).putFloat("fuelUsedL", 0).apply();
                    ingest("trip:0");
                    status = "트립/연비 초기화됨";
                    updateUi();
                }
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

        CollectorService.setListener(this);
        running = CollectorService.isRunning();
        // Paint persisted trip / latest values once the page has loaded.
        webView.postDelayed(new Runnable() {
            @Override public void run() {
                Map<String, Double> latest = CollectorService.latestValues();
                if (!latest.isEmpty()) {
                    onValues(latest);
                } else {
                    SharedPreferences prefs = getSharedPreferences("metersbox", MODE_PRIVATE);
                    ingest("trip:" + String.format(Locale.US, "%.3f",
                            prefs.getFloat("tripKm", 0)));
                }
            }
        }, 2000);
        requestPermissions();
        refreshDevices();
        updateUi();
        // Auto-start when an OBDLink is already paired: one less tap in the car.
        if (!running && selectedDevice() != null && hasBluetoothPermission()) startCollector();
    }

    // Back goes one page level up first (gauge -> previews -> styles, the
    // page's MiatoffMeters.back()); only at the top level does it leave the
    // activity, back to the 2077 home. The collector keeps running in
    // CollectorService either way.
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

    @Override
    protected void onResume() {
        super.onResume();
        CollectorService.setListener(this);
        running = CollectorService.isRunning();
        Map<String, Double> latest = CollectorService.latestValues();
        if (!latest.isEmpty()) onValues(latest);
        updateUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        CollectorService.saveTripNow();
    }

    @Override
    protected void onDestroy() {
        // Display goes away; the foreground service keeps collecting.
        CollectorService.setListener(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------- service feed

    @Override
    public void onValues(final Map<String, Double> values) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Double> e : values.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(e.getKey()).append(':')
                    .append(String.format(Locale.US, "%.3f", e.getValue()));
        }
        ingest(sb.toString());
    }

    @Override
    public void onStatus(final String s, final String bridge, final boolean isRunning) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                status = s;
                bridgeInfo = bridge;
                running = isRunning;
                updateUi();
            }
        });
    }

    private void ingest(final String pairs) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (webView != null) {
                    webView.evaluateJavascript(
                            "window.MeterData&&MeterData.ingest({" + pairs + "})", null);
                }
            }
        });
    }

    // ------------------------------------------------------------------ UI

    private boolean hasBluetoothPermission() {
        return Build.VERSION.SDK_INT < 31
                || checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                        == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        List<String> want = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission("android.permission.BLUETOOTH_CONNECT")
                    != PackageManager.PERMISSION_GRANTED) {
                want.add("android.permission.BLUETOOTH_CONNECT");
            }
            if (checkSelfPermission("android.permission.BLUETOOTH_SCAN")
                    != PackageManager.PERMISSION_GRANTED) {
                want.add("android.permission.BLUETOOTH_SCAN");
            }
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
            want.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!want.isEmpty()) {
            requestPermissions(want.toArray(new String[0]), 1);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshDevices();
        updateUi();
        if (!CollectorService.isRunning() && selectedDevice() != null
                && hasBluetoothPermission()) startCollector();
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
        BluetoothDevice device = selectedDevice();
        if (device == null) {
            status = "기기를 먼저 선택하세요";
            updateUi();
            return;
        }
        CollectorService.start(this, device.getAddress());
        running = true;
        updateUi();
    }

    private void updateUi() {
        if (statusView == null) return;
        statusView.setText("상태: " + status
                + (bridgeInfo.isEmpty() ? "" : " · " + bridgeInfo)
                + " · " + CollectorService.raceBoxStatus());
        startButton.setText(running ? "중지" : "시작");
    }
}
