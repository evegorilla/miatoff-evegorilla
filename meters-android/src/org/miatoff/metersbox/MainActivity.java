package org.miatoff.metersbox;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RaceLink: signal forwarding only. Receives OBDLink MX+ (Bluetooth SPP)
 * and RaceBox Mini (BLE) in CollectorService and serves live.txt on
 * :8765 for the CMU Race screen, plus the same body pushed over a
 * WebSocket on :8766/live (v3.1.0). No gauges, no home launcher here;
 * this screen is status + start/stop + auto-start toggle only.
 */
public class MainActivity extends Activity implements CollectorService.Listener {
    private Spinner deviceSpinner;
    private Button startButton;
    private TextView obdTitle;
    private TextView gpsTitle;
    private TextView obdView;
    private TextView raceBoxView;
    private TextView sendView;
    private final List<BluetoothDevice> devices = new ArrayList<BluetoothDevice>();
    private volatile boolean running;
    private String status = "중지됨";
    private String bridgeInfo = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // Landscape only: the box display is wide and short.
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int gap = (int) (12 * density);

        // Landscape: left = three stacked cards (OBD / GPS / 전송)
        // like the portrait screen, right = one big 시작/중지.
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(0xFF101218);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        root.addView(left, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 2f));

        TextView title = new TextView(this);
        title.setText("RaceLink");
        title.setTextColor(0xFFFF3C50);
        title.setTextSize(28);
        left.addView(title);

        // Card 1: OBD : <actual device name> (status + device picker)
        LinearLayout obdCard = card(0xFF5AB4FF, density);
        obdTitle = cardTitle("OBD : OBDLink MX+");
        obdCard.addView(obdTitle);
        obdView = cardBody();
        obdCard.addView(obdView);
        deviceSpinner = new Spinner(this);
        deviceSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view,
                                                 int position, long id) { updateUi(); }
            @Override public void onNothingSelected(AdapterView<?> parent) { updateUi(); }
        });
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        spinnerParams.topMargin = gap / 2;
        obdCard.addView(deviceSpinner, spinnerParams);
        left.addView(obdCard, cardParams(gap));

        // Card 2: GPS : <actual device name>
        LinearLayout raceBoxCard = card(0xFF78FFAA, density);
        gpsTitle = cardTitle("GPS : RaceBox Mini");
        raceBoxCard.addView(gpsTitle);
        raceBoxView = cardBody();
        raceBoxCard.addView(raceBoxView);
        left.addView(raceBoxCard, cardParams(gap));

        // Card 3: 전송 (live.txt bridge)
        LinearLayout sendCard = card(0xFFFFAA5A, density);
        sendCard.addView(cardTitle("전송 : MX-5 ND"));
        sendView = cardBody();
        sendCard.addView(sendView);
        left.addView(sendCard, cardParams(gap));

        // Right: moderate start/stop toggle, slightly above center;
        // the logic note under it moves up with the button.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER);
        right.setPadding(0, 0, 0, (int) (56 * density));
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
        rightParams.leftMargin = pad;
        root.addView(right, rightParams);

        startButton = new Button(this);
        startButton.setText("시작");
        startButton.setTextSize(32);
        startButton.setTextColor(Color.WHITE);
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (CollectorService.isRunning()) {
                    CollectorService.stop(MainActivity.this);
                } else {
                    startCollector();
                }
            }
        });
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (120 * density));
        startParams.leftMargin = pad;
        startParams.rightMargin = pad;
        right.addView(startButton, startParams);

        // Logic note under the button, small print.
        TextView logicNote = new TextView(this);
        logicNote.setText("OBD·GPS 수신 → 웹소켓 → Race 화면");
        logicNote.setTextColor(0xFF8A94AC);
        logicNote.setTextSize(13);
        logicNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = gap;
        noteParams.leftMargin = pad;
        noteParams.rightMargin = pad;
        right.addView(logicNote, noteParams);

        // Auto-start toggle (v3.1.0): boot + app launch, persisted.
        Switch autoStartSwitch = new Switch(this);
        autoStartSwitch.setText("부팅/앱 시작 시 자동 실행");
        autoStartSwitch.setTextColor(0xFFBEC8DC);
        autoStartSwitch.setTextSize(15);
        autoStartSwitch.setGravity(Gravity.CENTER);
        autoStartSwitch.setChecked(CollectorService.autoStartEnabled(this));
        autoStartSwitch.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(
                            CompoundButton button, boolean isChecked) {
                        CollectorService.setAutoStartEnabled(
                                MainActivity.this, isChecked);
                        if (isChecked && !CollectorService.isRunning()
                                && selectedDevice() != null
                                && hasBluetoothPermission()) {
                            startCollector();
                        }
                    }
                });
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        switchParams.topMargin = gap;
        switchParams.gravity = Gravity.CENTER_HORIZONTAL;
        right.addView(autoStartSwitch, switchParams);

        setContentView(root);

        CollectorService.setListener(this);
        running = CollectorService.isRunning();
        requestPermissions();
        refreshDevices();
        updateUi();
        if (!running && CollectorService.autoStartEnabled(this)
                && selectedDevice() != null && hasBluetoothPermission()) startCollector();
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
        if (!CollectorService.isRunning() && CollectorService.autoStartEnabled(this)
                && selectedDevice() != null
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

    private LinearLayout card(int strokeColor, float density) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int inner = (int) (14 * density);
        card.setPadding(inner, inner, inner, inner);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1E2230);
        bg.setCornerRadius(16 * density);
        bg.setStroke(Math.max(2, (int) (2 * density)), strokeColor);
        card.setBackground(bg);
        return card;
    }

    private TextView cardTitle(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(Color.WHITE);
        v.setTextSize(20);
        return v;
    }

    private TextView cardBody() {
        TextView v = new TextView(this);
        v.setTextColor(0xFFBEC8DC);
        v.setTextSize(16);
        return v;
    }

    private LinearLayout.LayoutParams cardParams(int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        p.topMargin = gap;
        return p;
    }

    private String deviceName(BluetoothDevice device, String fallback) {
        if (device != null) {
            try {
                String name = device.getName();
                if (name != null && !name.trim().isEmpty()) return name.trim();
            } catch (SecurityException ignored) { }
        }
        return fallback;
    }

    private void updateUi() {
        if (obdView == null) return;
        String obdName = CollectorService.obdDeviceName();
        if (obdName.isEmpty()) obdName = deviceName(selectedDevice(), "OBDLink MX+");
        obdTitle.setText("OBD : " + obdName);
        String gpsName = CollectorService.raceBoxDeviceName();
        gpsTitle.setText("GPS : " + (gpsName.isEmpty() ? "RaceBox Mini" : gpsName));
        obdView.setText(status);
        raceBoxView.setText(CollectorService.raceBoxStatus());
        sendView.setText(bridgeInfo.isEmpty()
                ? "live.txt \u2192 CMU (:8765 대기)\nws://\u2026:8766/live 대기"
                : bridgeInfo);
        startButton.setText(running ? "중지" : "시작");
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(running ? 0xFF3A3F4E : 0xFFC8102E);
        bg.setCornerRadius(20 * getResources().getDisplayMetrics().density);
        startButton.setBackground(bg);
    }
}
