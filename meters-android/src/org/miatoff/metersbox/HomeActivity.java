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
 * 2077-style HOME menu (v1.4), matching the user's screenshot: black grid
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

            float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.34f;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            switch (index) {
                case 0: drawNav(c, cx, cy, r); break;
                case 1: drawGauge(c, cx, cy, r); break;
                case 2: drawSteering(c, cx, cy, r); break;
                case 3: drawMusic(c, cx, cy, r); break;
                case 4: drawPhone(c, cx, cy, r); break;
                default: drawGear(c, cx, cy, r); break;
            }
        }

        private void fill(int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }

        private void stroke(int color, float width) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
            paint.setStrokeWidth(width);
        }

        private float px(float cx, float r, double deg) {
            return cx + (float) Math.cos(Math.toRadians(deg)) * r;
        }

        private float py(float cy, float r, double deg) {
            return cy + (float) Math.sin(Math.toRadians(deg)) * r;
        }

        /** Bold filled navigation arrow with a centre notch, as in the original. */
        private void drawNav(Canvas c, float cx, float cy, float r) {
            fill(YELLOW);
            Path p = new Path();
            p.moveTo(cx, cy - r * 1.05f);
            p.lineTo(cx + r * 0.72f, cy + r * 0.92f);
            p.lineTo(cx, cy + r * 0.38f);
            p.lineTo(cx - r * 0.72f, cy + r * 0.92f);
            p.close();
            c.drawPath(p, paint);
        }

        /** Speedometer: open arc, tick marks, red needle pointing upper-right. */
        private void drawGauge(Canvas c, float cx, float cy, float r) {
            stroke(YELLOW, r * 0.13f);
            c.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), 150, 240, false, paint);
            paint.setStrokeWidth(r * 0.09f);
            for (int i = 0; i <= 8; i++) {
                double a = 150 + i * 30;
                c.drawLine(px(cx, r * 0.70f, a), py(cy, r * 0.70f, a),
                        px(cx, r * 0.88f, a), py(cy, r * 0.88f, a), paint);
            }
            stroke(0xFFFF2A4D, r * 0.11f);
            c.drawLine(cx, cy, px(cx, r * 0.80f, -38), py(cy, r * 0.80f, -38), paint);
            fill(YELLOW);
            c.drawCircle(cx, cy, r * 0.16f, paint);
            fill(Color.BLACK);
            c.drawCircle(cx, cy, r * 0.07f, paint);
        }

        /** Steering wheel: outer ring, left/right/down spokes, centre hub. */
        private void drawSteering(Canvas c, float cx, float cy, float r) {
            stroke(YELLOW, r * 0.14f);
            c.drawCircle(cx, cy, r * 0.93f, paint);
            paint.setStrokeWidth(r * 0.13f);
            c.drawLine(cx - r * 0.20f, cy, cx - r * 0.88f, cy - r * 0.06f, paint);
            c.drawLine(cx + r * 0.20f, cy, cx + r * 0.88f, cy - r * 0.06f, paint);
            c.drawLine(cx, cy + r * 0.20f, cx, cy + r * 0.88f, paint);
            fill(YELLOW);
            c.drawCircle(cx, cy, r * 0.28f, paint);
            fill(Color.BLACK);
            c.drawCircle(cx, cy, r * 0.10f, paint);
        }

        /** Eighth note: oval head, tall stem, curved flag. */
        private void drawMusic(Canvas c, float cx, float cy, float r) {
            float stemX = cx + r * 0.30f;
            stroke(YELLOW, r * 0.15f);
            c.drawLine(stemX, cy + r * 0.52f, stemX, cy - r * 0.98f, paint);
            fill(YELLOW);
            Path flag = new Path();
            flag.moveTo(stemX, cy - r * 1.02f);
            flag.cubicTo(cx + r * 0.78f, cy - r * 0.92f,
                    cx + r * 0.88f, cy - r * 0.55f,
                    cx + r * 0.72f, cy - r * 0.18f);
            flag.cubicTo(cx + r * 0.62f, cy - r * 0.48f,
                    cx + r * 0.48f, cy - r * 0.62f,
                    stemX, cy - r * 0.66f);
            flag.close();
            c.drawPath(flag, paint);
            c.save();
            c.rotate(-22, cx - r * 0.08f, cy + r * 0.62f);
            c.drawOval(new RectF(cx - r * 0.52f, cy + r * 0.38f,
                    cx + r * 0.36f, cy + r * 0.88f), paint);
            c.restore();
        }

        /**
         * Classic telephone handset as one filled crescent: earpiece top-left,
         * mouthpiece bottom-right, thick curved grip through the lower-left.
         * Path in a 24x24 box (standard handset silhouette), scaled to 2r.
         */
        private void drawPhone(Canvas c, float cx, float cy, float r) {
            fill(YELLOW);
            Path p = new Path();
            p.moveTo(6.62f, 10.79f);
            p.cubicTo(8.06f, 13.62f, 10.38f, 15.93f, 13.21f, 17.38f);
            p.lineTo(15.41f, 15.18f);
            p.cubicTo(15.68f, 14.91f, 16.08f, 14.82f, 16.43f, 14.94f);
            p.cubicTo(17.55f, 15.31f, 18.76f, 15.51f, 20.0f, 15.51f);
            p.cubicTo(20.55f, 15.51f, 21.0f, 15.96f, 21.0f, 16.51f);
            p.lineTo(21.0f, 20.0f);
            p.cubicTo(21.0f, 20.55f, 20.55f, 21.0f, 20.0f, 21.0f);
            p.cubicTo(10.61f, 21.0f, 3.0f, 13.39f, 3.0f, 4.0f);
            p.cubicTo(3.0f, 3.45f, 3.45f, 3.0f, 4.0f, 3.0f);
            p.lineTo(7.5f, 3.0f);
            p.cubicTo(8.05f, 3.0f, 8.5f, 3.45f, 8.5f, 4.0f);
            p.cubicTo(8.5f, 5.25f, 8.7f, 6.45f, 9.07f, 7.57f);
            p.cubicTo(9.18f, 7.92f, 9.1f, 8.31f, 8.82f, 8.59f);
            p.lineTo(6.62f, 10.79f);
            p.close();
            float s = (r * 2.1f) / 24f;
            c.save();
            c.translate(cx - 12f * s, cy - 12f * s);
            c.scale(s, s);
            c.drawPath(p, paint);
            c.restore();
        }

        /** Eight-tooth gear as one filled path with a centre hole. */
        private void drawGear(Canvas c, float cx, float cy, float r) {
            fill(YELLOW);
            Path p = new Path();
            int teeth = 8;
            for (int i = 0; i < teeth; i++) {
                double a = i * 360.0 / teeth - 90;
                // root -> tooth flank -> tooth tip -> flank -> root
                double[] angs = {a - 15, a - 9, a + 9, a + 15};
                float[] rads = {r * 0.72f, r * 1.0f, r * 1.0f, r * 0.72f};
                for (int k = 0; k < 4; k++) {
                    float x = px(cx, rads[k], angs[k]);
                    float y = py(cy, rads[k], angs[k]);
                    if (i == 0 && k == 0) p.moveTo(x, y); else p.lineTo(x, y);
                }
            }
            p.close();
            c.drawPath(p, paint);
            c.drawCircle(cx, cy, r * 0.72f, paint);
            fill(Color.BLACK);
            c.drawCircle(cx, cy, r * 0.34f, paint);
        }
    }
}
