package org.miatoff.metersbox;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RaceLink: signal forwarding only. Receives OBDLink MX+ (Bluetooth SPP)
 * and RaceBox Mini (BLE) in CollectorService and serves live.txt on
 * :8765 for the CMU Race screen. No gauges, no home launcher here;
 * this screen is status + start/stop only.
 */
public class MainActivity extends Activity implements CollectorService.Listener {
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

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101218);
        root.setPadding(pad, pad, pad, pad);
        root.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("RaceLink");
        title.setTextColor(Color.WHITE);
        title.setTextSize(40);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("OBDLink MX+ · RaceBox Mini 수신 → live.txt 전송");
        sub.setTextColor(0xFFB8C0D0);
        sub.setTextSize(16);
        root.addView(sub);

        deviceSpinner = new Spinner(this);
        root.addView(deviceSpinner);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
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
        row.addView(startButton);
        Button resetButton = new Button(this);
        resetButton.setText("트립리셋 (길게)");
        resetButton.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (CollectorService.isRunning()) CollectorService.resetTrip();
                status = "트립/연비 초기화됨";
                updateUi();
                return true;
            }
        });
        row.addView(resetButton);
        root.addView(row);

        statusView = new TextView(this);
        statusView.setTextColor(Color.WHITE);
        statusView.setTextSize(18);
        root.addView(statusView);
        setContentView(root);

        CollectorService.setListener(this);
        running = CollectorService.isRunning();
        requestPermissions();
        refreshDevices();
        updateUi();
        if (!running && selectedDevice() != null && hasBluetoothPermission()) startCollector();
    }

    @Override
    protected void onResume() {
        super.onResume();
        CollectorService.setListener(this);
        running = CollectorService.isRunning();
        updateUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        CollectorService.saveTripNow();
    }

    @Override
    protected void onDestroy() {
        CollectorService.setListener(null);
        super.onDestroy();
    }

    @Override
    public void onValues(Map<String, Double> values) {
        // Status screen only; values go out through live.txt.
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
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 1);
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
                + (bridgeInfo.isEmpty() ? "" : "\n" + bridgeInfo)
                + "\n" + CollectorService.raceBoxStatus());
        startButton.setText(running ? "중지" : "시작");
    }
}
