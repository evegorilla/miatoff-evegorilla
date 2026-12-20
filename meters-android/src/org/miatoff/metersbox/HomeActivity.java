package org.miatoff.metersbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 2077-style HOME menu (v1.3), matching the user's screenshot: black grid
 * background, yellow header bar, six angular tiles.
 *
 * Tap a tile to launch its assigned app; long-press to reassign from the
 * installed launchable apps. Assignments persist in SharedPreferences
 * ("tile_pkg_<n>"). Special values: "__meters__" (internal gauges),
 * "__settings__" (Android Settings), "" (unassigned -> tap opens picker).
 * Defaults when nothing is stored: NAVIGATION -> TMap (com.skt.tmap.ku) if
 * installed, METERS -> internal, ENTERTAINMENT -> YouTube if installed,
 * SETTINGS -> Android Settings, ANDROID AUTO / COMMUNICATION unassigned
 * (the box is CarPlay-fixed, so an AA app may not exist at all).
 *
 * Back from the Meters screen returns here; the collector stops when the
 * Meters activity is destroyed and auto-starts again on re-entry.
 */
public class HomeActivity extends Activity {
    static final int YELLOW = 0xFFFCEE0A;
    private static final String[] TITLES = {
            "NAVIGATION", "METERS", "ANDROID AUTO",
            "ENTERTAINMENT", "COMMUNICATION", "SETTINGS"};
    private static final String[] DEFAULT_PKGS = {
            "com.skt.tmap.ku", "__meters__", "",
            "com.google.android.youtube", "", "__settings__"};

    private SharedPreferences prefs;
    private final TextView[] subLabels = new TextView[6];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        prefs = getSharedPreferences("metersbox", MODE_PRIVATE);
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding((int) (18 * d), (int) (14 * d), (int) (18 * d), (int) (10 * d));

        // Header bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = new TextView(this);
        title.setText("  MIATOFF  // HOME · MX-5 ND");
        title.setTextColor(Color.BLACK);
        title.setBackgroundColor(YELLOW);
        title.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        title.setTextSize(20);
        title.setPadding(0, (int) (4 * d), 0, (int) (4 * d));
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 3f));
        TextView sys = new TextView(this);
        sys.setText("SYS ONLINE");
        sys.setTextColor(0xFF9A9A7A);
        sys.setTypeface(Typeface.MONOSPACE);
        sys.setTextSize(13);
        sys.setGravity(android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
        header.addView(sys, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);
        root.addView(spacer(d, 14));

        // Tiles 3 x 2
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setRowCount(2);
        for (int i = 0; i < 6; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding((int) (7 * d), (int) (5 * d), (int) (7 * d), (int) (5 * d));
            TileView tile = new TileView(this, i);
            cell.addView(tile, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            TextView label = new TextView(this);
            label.setText(TITLES[i]);
            label.setTextColor(YELLOW);
            label.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            label.setTextSize(19);
            label.setGravity(android.view.Gravity.CENTER);
            cell.addView(label);
            TextView sub = new TextView(this);
            sub.setTextColor(0xFF8A8A6A);
            sub.setTypeface(Typeface.MONOSPACE);
            sub.setTextSize(10);
            sub.setGravity(android.view.Gravity.CENTER);
            sub.setSingleLine(true);
            subLabels[i] = sub;
            cell.addView(sub);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onTileTap(idx); }
            });
            cell.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    showPicker(idx);
                    return true;
                }
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / 3, 1f), GridLayout.spec(i % 3, 1f));
            lp.width = 0;
            lp.height = 0;
            grid.addView(cell, lp);
        }
        root.addView(grid, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Footer strip
        root.addView(spacer(d, 8));
        View strip = new View(this);
        strip.setBackgroundColor(YELLOW);
        root.addView(strip, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(2, (int) (3 * d))));
        TextView foot = new TextView(this);
        foot.setText("NODE 74.00.324 · LINK STABLE · 길게 누르면 앱 지정");
        foot.setTextColor(0xFF8A8A6A);
        foot.setTypeface(Typeface.MONOSPACE);
        foot.setTextSize(11);
        foot.setGravity(android.view.Gravity.CENTER);
        foot.setPadding(0, (int) (4 * d), 0, 0);
        root.addView(foot);

        setContentView(root);
        refreshSubLabels();
    }

    private View spacer(float d, int dp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, (int) (dp * d)));
        return v;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSubLabels();
    }

    private String assignedPkg(int idx) {
        String stored = prefs.getString("tile_pkg_" + idx, null);
        return stored != null ? stored : DEFAULT_PKGS[idx];
    }

    private boolean isInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private String appLabel(String pkg) {
        if ("__meters__".equals(pkg)) return "MiatOff Meters";
        if ("__settings__".equals(pkg)) return "Android 설정";
        if (pkg == null || pkg.isEmpty()) return "미지정 — 눌러서 선택";
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg + " (없음)";
        }
    }

    private void refreshSubLabels() {
        for (int i = 0; i < 6; i++) subLabels[i].setText(appLabel(assignedPkg(i)));
    }

    private void onTileTap(int idx) {
        String pkg = assignedPkg(idx);
        if (pkg == null || pkg.isEmpty() || (!pkg.startsWith("__") && !isInstalled(pkg))) {
            if (pkg != null && !pkg.isEmpty()) {
                Toast.makeText(this, appLabel(pkg) + " — 앱을 다시 지정하세요", Toast.LENGTH_SHORT).show();
            }
            showPicker(idx);
            return;
        }
        launch(pkg);
    }

    private void launch(String pkg) {
        try {
            if ("__meters__".equals(pkg)) {
                startActivity(new Intent(this, MainActivity.class));
            } else if ("__settings__".equals(pkg)) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } else {
                Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
                if (intent == null) {
                    Toast.makeText(this, "실행할 수 없는 앱입니다", Toast.LENGTH_SHORT).show();
                    return;
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            }
        } catch (Exception e) {
            Toast.makeText(this, "실행 실패: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /** App picker: special entries first, then launchable apps sorted by label. */
    private void showPicker(final int idx) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        final List<String> labels = new ArrayList<String>();
        final List<String> pkgs = new ArrayList<String>();
        labels.add("MiatOff Meters (내장 게이지)");
        pkgs.add("__meters__");
        labels.add("Android 설정");
        pkgs.add("__settings__");
        labels.add("미지정으로 비우기");
        pkgs.add("");
        List<String[]> apps = new ArrayList<String[]>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            apps.add(new String[]{String.valueOf(ri.loadLabel(pm)), pkg,
                    ri.activityInfo.name});
        }
        Collections.sort(apps, new Comparator<String[]>() {
            @Override public int compare(String[] a, String[] b) {
                return a[0].compareToIgnoreCase(b[0]);
            }
        });
        final List<String[]> appList = apps;
        for (String[] a : apps) {
            labels.add(a[0]);
            pkgs.add(a[1]);
        }
        new AlertDialog.Builder(this)
                .setTitle(TITLES[idx] + " 앱 지정")
                .setItems(labels.toArray(new CharSequence[0]),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                prefs.edit().putString("tile_pkg_" + idx, pkgs.get(which)).apply();
                                refreshSubLabels();
                            }
                        })
                .show();
    }

    /** Angular 2077 tile with a canvas-drawn icon; no external assets. */
    static class TileView extends View {
        private final int index;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        TileView(android.content.Context ctx, int index) {
            super(ctx);
            this.index = index;
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            float cut = Math.min(w, h) * 0.16f;
            Path tile = new Path();
            tile.moveTo(cut, 2);
            tile.lineTo(w - 2, 2);
            tile.lineTo(w - 2, h - cut);
            tile.lineTo(w - cut, h - 2);
            tile.lineTo(2, h - 2);
            tile.lineTo(2, cut);
            tile.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0D0D0D);
            c.drawPath(tile, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.5f);
            paint.setColor(0xFFB8B060);
            c.drawPath(tile, paint);

            // index number, top-left
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFFCFCF9A);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextSize(h * 0.13f);
            c.drawText(String.format("0%d", index + 1), w * 0.05f, h * 0.2f, paint);

            // hatch marks, bottom-right
            paint.setColor(0xFF6A6A4A);
            paint.setStrokeWidth(3f);
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < 5; i++) {
                float x = w * 0.68f + i * w * 0.055f;
                c.drawLine(x, h * 0.88f, x + w * 0.03f, h * 0.8f, paint);
            }

            float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.3f;
            paint.setColor(YELLOW);
            paint.setStyle(Paint.Style.FILL);
            switch (index) {
                case 0: { // navigation arrow
                    Path p = new Path();
                    p.moveTo(cx, cy - r);
                    p.lineTo(cx + r * 0.75f, cy + r);
                    p.lineTo(cx, cy + r * 0.35f);
                    p.lineTo(cx - r * 0.75f, cy + r);
                    p.close();
                    c.drawPath(p, paint);
                    break;
                }
                case 1: { // gauge
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(r * 0.16f);
                    RectF arc = new RectF(cx - r, cy - r, cx + r, cy + r);
                    c.drawArc(arc, 150, 240, false, paint);
                    paint.setColor(0xFFFF2A4A);
                    paint.setStrokeWidth(r * 0.13f);
                    double a = Math.toRadians(-35);
                    c.drawLine(cx, cy, cx + (float) Math.cos(a) * r * 0.85f,
                            cy + (float) Math.sin(a) * r * 0.85f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(YELLOW);
                    c.drawCircle(cx, cy, r * 0.14f, paint);
                    break;
                }
                case 2: { // steering wheel
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(r * 0.15f);
                    c.drawCircle(cx, cy, r, paint);
                    c.drawLine(cx - r, cy, cx + r, cy, paint);
                    c.drawLine(cx, cy, cx, cy + r, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(cx, cy, r * 0.2f, paint);
                    break;
                }
                case 3: { // music note
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(r * 0.14f);
                    c.drawLine(cx + r * 0.1f, cy + r * 0.55f, cx + r * 0.1f, cy - r * 0.9f, paint);
                    c.drawLine(cx + r * 0.1f, cy - r * 0.9f, cx + r * 0.75f, cy - r * 0.65f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.save();
                    c.rotate(-20, cx - r * 0.25f, cy + r * 0.6f);
                    c.drawOval(new RectF(cx - r * 0.65f, cy + r * 0.35f,
                            cx + r * 0.15f, cy + r * 0.85f), paint);
                    c.restore();
                    break;
                }
                case 4: { // phone handset (arc band)
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(r * 0.42f);
                    RectF arc = new RectF(cx - r * 0.85f, cy - r * 0.85f,
                            cx + r * 0.85f, cy + r * 0.85f);
                    c.drawArc(arc, 115, 140, false, paint);
                    break;
                }
                default: { // gear
                    paint.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4;
                        float x = cx + (float) Math.cos(a) * r * 0.92f;
                        float y = cy + (float) Math.sin(a) * r * 0.92f;
                        c.save();
                        c.rotate((float) Math.toDegrees(a), x, y);
                        c.drawRect(x - r * 0.13f, y - r * 0.22f, x + r * 0.13f, y + r * 0.22f, paint);
                        c.restore();
                    }
                    c.drawCircle(cx, cy, r * 0.78f, paint);
                    paint.setColor(Color.BLACK);
                    c.drawCircle(cx, cy, r * 0.34f, paint);
                    break;
                }
            }
        }
    }
}
