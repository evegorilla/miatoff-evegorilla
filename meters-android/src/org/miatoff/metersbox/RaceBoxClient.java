package org.miatoff.metersbox;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * RaceBox Mini BLE client: scan (name "RaceBox Mini ..." + Nordic UART
 * service), connect, subscribe to TX notifications, parse the 25 Hz data
 * message (see RaceBoxParser for the protocol source), auto-reconnect by
 * rescanning. Runs alongside the OBDLink SPP collector; CollectorService
 * owns the instance and mirrors the latest sample into /live.txt.
 */
final class RaceBoxClient {
    interface Listener {
        void onRaceBoxSample(RaceBoxParser.Sample sample, String deviceName);
        void onRaceBoxState(boolean connected, String deviceName);
    }

    static final UUID UART_SERVICE = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
    static final UUID UART_TX = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");
    private static final long RESCAN_DELAY_MS = 3000;
    private static final long SCAN_WINDOW_MS = 15000;

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RaceBoxParser parser = new RaceBoxParser();
    private volatile boolean wanted = false;
    private volatile boolean connected = false;
    private volatile String deviceName = "";
    private BluetoothGatt gatt;
    private BluetoothLeScanner scanner;
    private boolean scanning = false;

    RaceBoxClient(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    boolean isConnected() { return connected; }
    String deviceName() { return deviceName; }

    void start() {
        if (wanted) return;
        wanted = true;
        scan();
    }

    void stop() {
        wanted = false;
        stopScan();
        BluetoothGatt g = gatt;
        gatt = null;
        if (g != null) {
            try { g.disconnect(); } catch (Exception ignored) { }
            try { g.close(); } catch (Exception ignored) { }
        }
        setConnected(false, deviceName);
    }

    private void setConnected(boolean c, String name) {
        boolean changed = connected != c || !deviceName.equals(name);
        connected = c;
        deviceName = name;
        if (changed) listener.onRaceBoxState(c, name);
    }

    private void scan() {
        if (!wanted || connected || scanning) return;
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            handler.postDelayed(new Runnable() {
                @Override public void run() { scan(); }
            }, RESCAN_DELAY_MS);
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) return;
        List<ScanFilter> filters = new ArrayList<ScanFilter>();
        filters.add(new ScanFilter.Builder()
                .setServiceUuid(new ParcelUuid(UART_SERVICE)).build());
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try {
            scanner.startScan(filters, settings, scanCallback);
            scanning = true;
        } catch (SecurityException e) {
            // BLUETOOTH_SCAN not granted yet; retry after the user grants it.
            handler.postDelayed(new Runnable() {
                @Override public void run() { scan(); }
            }, RESCAN_DELAY_MS);
            return;
        }
        // Bounded scan windows: restart periodically so a device that
        // appears later (powered on in the car) is picked up reliably.
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (scanning && !connected) { stopScan(); scan(); }
            }
        }, SCAN_WINDOW_MS);
    }

    private void stopScan() {
        if (scanner != null && scanning) {
            try { scanner.stopScan(scanCallback); } catch (Exception ignored) { }
        }
        scanning = false;
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            String name = null;
            try { name = device.getName(); } catch (SecurityException ignored) { }
            if (name == null && result.getScanRecord() != null) {
                name = result.getScanRecord().getDeviceName();
            }
            if (name == null || !name.startsWith("RaceBox ")) return;
            stopScan();
            deviceName = name;
            try {
                gatt = device.connectGatt(ctx, false, gattCallback,
                        BluetoothDevice.TRANSPORT_LE);
            } catch (SecurityException e) {
                scheduleRescan();
            }
        }

        @Override public void onScanFailed(int errorCode) {
            scanning = false;
            scheduleRescan();
        }
    };

    private void scheduleRescan() {
        if (!wanted) return;
        handler.postDelayed(new Runnable() {
            @Override public void run() { scan(); }
        }, RESCAN_DELAY_MS);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                try { g.requestMtu(247); } catch (Exception ignored) { }
                try { g.discoverServices(); } catch (SecurityException ignored) { }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (gatt == g) gatt = null;
                try { g.close(); } catch (Exception ignored) { }
                setConnected(false, deviceName);
                scheduleRescan();
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService svc = g.getService(UART_SERVICE);
            BluetoothGattCharacteristic tx = svc != null ? svc.getCharacteristic(UART_TX) : null;
            if (tx == null) {
                try { g.disconnect(); } catch (Exception ignored) { }
                return;
            }
            try {
                g.setCharacteristicNotification(tx, true);
                BluetoothGattDescriptor cccd = tx.getDescriptor(CCCD);
                if (cccd != null) {
                    cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    g.writeDescriptor(cccd);
                }
            } catch (SecurityException ignored) { }
            setConnected(true, deviceName);
        }

        @Override public void onCharacteristicChanged(BluetoothGatt g,
                                                      BluetoothGattCharacteristic ch) {
            byte[] value = ch.getValue();
            if (value == null || value.length == 0) return;
            List<RaceBoxParser.Sample> samples;
            synchronized (parser) {
                samples = parser.feed(value, 0, value.length);
            }
            for (RaceBoxParser.Sample s : samples) {
                listener.onRaceBoxSample(s, deviceName);
            }
        }
    };
}
