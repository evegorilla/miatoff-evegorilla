// SPDX-License-Identifier: GPL-3.0-or-later
import { crisp, fontString, measurement, pixel, rect, segmentBox, snapRect, styleFor } from "./layout.mjs";
import {
  range,
  toUnit,
  fromUnit,
  displayUnit,
  pageTheme,
  zones,
  zoneColor,
} from "./model.mjs";
const GREEN = "#3ddc84",
  AMBER = "#ffba55";
// A tick count that gives round scale labels (1, 2, 2.5 or 5 times a power of ten).
// Math.floor(log10(x)) the way the car computes it (no Math.log10 there); the epsilon keeps exact powers of ten exact.
const log10floor = (x) => Math.floor(Math.log(x) / Math.LN10 + 1e-9);
function niceCount(span, limit) {
  for (let n = limit; n >= 2; n--) {
    const step = span / n,
      p = Math.pow(10, log10floor(step)),
      f = step / p;
    if ([1, 2, 2.5, 5, 10].some((k) => Math.abs(f - k) < 1e-9)) return n;
  }
  // Otherwise steps in tens (or the matching power of ten), whole-number steps, or just the ends.
  const unit = Math.pow(10, Math.max(0, log10floor(span) - 1));
  for (let n = limit; n >= 2; n--)
    if (Math.abs(span / n / unit - Math.round(span / n / unit)) < 1e-9) return n;
  for (let n = limit; n >= 2; n--)
    if (Math.abs(span / n - Math.round(span / n)) < 1e-9) return n;
  return 1;
}
const caches = { background: new Map(), finish: new Map(), images: new Map() };
function cache(map, key, create, limit) {
  if (map.has(key)) return map.get(key);
  const item = create();
  map.set(key, item);
  while (map.size > limit) map.delete(map.keys().next().value);
  return item;
}
const layer = (w, h) => {
  const c = document.createElement("canvas");
  c.width = Math.max(1, Math.ceil(w));
  c.height = Math.max(1, Math.ceil(h));
  return c;
};
// Rounded rectangle from quarter circles: the car's browser has no roundRect, and its arcTo left steps in the corners.
export function roundedPath(c, x, y, w, h, radius) {
  const r = Math.max(0, Math.min(radius, w / 2, h / 2));
  c.beginPath();
  if (!(r > 0)) {
    c.rect(x, y, w, h);
    return;
  }
  c.moveTo(x + r, y);
  c.lineTo(x + w - r, y);
  c.arc(x + w - r, y + r, r, -Math.PI / 2, 0, false);
  c.lineTo(x + w, y + h - r);
  c.arc(x + w - r, y + h - r, r, 0, Math.PI / 2, false);
  c.lineTo(x + r, y + h);
  c.arc(x + r, y + h - r, r, Math.PI / 2, Math.PI, false);
  c.lineTo(x, y + r);
  c.arc(x + r, y + r, r, Math.PI, Math.PI * 1.5, false);
  c.closePath();
}
// A dashed circle drawn as short arcs (3 px on, 5 px off): the car has no setLineDash.
export function dashedCircle(c, cx, cy, radius, dash, gap) {
  if (!(radius > 0)) return;
  const n = Math.max(1, Math.round((Math.PI * 2 * radius) / (dash + gap))),
    step = (Math.PI * 2) / n,
    sweep = (step * dash) / (dash + gap);
  c.beginPath();
  for (let i = 0; i < n; i++) {
    const a = i * step;
    c.moveTo(cx + Math.cos(a) * radius, cy + Math.sin(a) * radius);
    c.arc(cx, cy, radius, a, a + sweep);
  }
  c.stroke();
}
export function shapePath(c, r, kind = "rounded", radius = 14, cut = 0) {
  if (kind !== "rounded") c.beginPath();
  if (kind === "circle") {
    c.arc(
      r.x + r.w / 2,
      r.y + r.h / 2,
      Math.max(0, Math.min(r.w, r.h) / 2),
      0,
      Math.PI * 2,
    );
  } else if (kind === "octagon") {
    for (let i = 0; i < 8; i++) {
      const a = ((i + 0.5) * Math.PI) / 4,
        x = Math.round(r.x + r.w / 2 + (Math.cos(a) * r.w) / 2),
        y = Math.round(r.y + r.h / 2 + (Math.sin(a) * r.h) / 2);
      i ? c.lineTo(x, y) : c.moveTo(x, y);
    }
    c.closePath();
  } else if (kind === "chamfer" || kind === "tab") {
    // Angular 2077 panels: chamfer cuts the top-left and bottom-right corners (like FX.chamfer in
    // meters/js/fx.js), tab only the bottom-right (the built-in header bar). `cut` is the cut size.
    const k = Math.max(0, Math.min(cut, r.w, r.h));
    if (kind === "chamfer") c.moveTo(r.x + k, r.y);
    else c.moveTo(r.x, r.y);
    c.lineTo(r.x + r.w, r.y);
    c.lineTo(r.x + r.w, r.y + r.h - k);
    c.lineTo(r.x + r.w - k, r.y + r.h);
    c.lineTo(r.x, r.y + r.h);
    if (kind === "chamfer") c.lineTo(r.x, r.y + k);
    c.closePath();
  } else if (kind === "rounded") roundedPath(c, r.x, r.y, r.w, r.h, radius);
  else c.rect(r.x, r.y, r.w, r.h);
}
function image(asset) {
  return cache(
    caches.images,
    asset.data,
    () => {
      const i = new Image();
      i.src = asset.data;
      i.onload = () => window.dispatchEvent(new Event("studio-assets-ready"));
      return i;
    },
    24,
  );
}
export function drawBackground(c, b, assets, mode = "night") {
  const key = JSON.stringify(b) + mode;
  const bg = cache(
    caches.background,
    key,
    () => {
      const out = layer(800, 480),
        x = out.getContext("2d");
      x.fillStyle = mode === "day" ? "#dce4e9" : b.color;
      x.fillRect(0, 0, 800, 480);
      if (["linear", "radial"].includes(b.kind)) {
        const radians = (b.angle * Math.PI) / 180,
          dx = Math.cos(radians) * 400,
          dy = Math.sin(radians) * 240,
          g =
            b.kind === "radial"
              ? x.createRadialGradient(400, 240, 0, 400, 240, 500)
              : x.createLinearGradient(400 - dx, 240 - dy, 400 + dx, 240 + dy);
        for (const stop of b.stops) g.addColorStop(stop.at, stop.color);
        x.fillStyle = g;
        x.fillRect(0, 0, 800, 480);
      }
      if (["grid", "carbon", "noise"].includes(b.kind)) {
        x.strokeStyle = x.fillStyle = b.color2;
        x.globalAlpha = b.textureOpacity;
        x.lineWidth = 1;
        if (b.kind === "grid") {
          for (let n = 0; n < 800; n += b.spacing) {
            x.beginPath();
            x.moveTo(pixel(n, 1), 0);
            x.lineTo(pixel(n, 1), 480);
            x.stroke();
          }
          for (let n = 0; n < 480; n += b.spacing) {
            x.beginPath();
            x.moveTo(0, pixel(n, 1));
            x.lineTo(800, pixel(n, 1));
            x.stroke();
          }
        } else
          for (let y = 0; y < 480; y += 8)
            for (let a = 0; a < 800; a += 8) {
              x.globalAlpha =
                b.kind === "noise"
                  ? (((a * 17 + y * 13) % 19) / 24) * b.textureOpacity
                  : b.textureOpacity;
              x.fillRect(a, y, b.kind === "noise" ? 2 : (y / 8) % 2 ? 6 : 3, 3);
            }
      }
      return out;
    },
    12,
  );
  c.drawImage(bg, 0, 0);
  if (b.kind === "image" && assets[b.asset]) {
    const i = image(assets[b.asset]);
    if (i.complete && i.naturalWidth) {
      const scale = (b.fit === "contain" ? Math.min : Math.max)(
          800 / i.naturalWidth,
          480 / i.naturalHeight,
        ),
        w = i.naturalWidth * scale,
        h = i.naturalHeight * scale;
      c.save();
      c.globalAlpha = b.opacity;
      c.drawImage(i, (800 - w) * b.x, (480 - h) * b.y, w, h);
      c.restore();
    }
  }
  c.fillStyle = `rgba(0,0,0,${b.dim})`;
  c.fillRect(0, 0, 800, 480);
}
function panel(c, w, m) {
  const s = m.style;
  if (m.effect === "flat") return;
  const key = JSON.stringify([
    w.w,
    w.h,
    m.panel.x - w.x,
    m.panel.y - w.y,
    m.panel.w,
    m.panel.h,
    m.radius,
    m.effect,
    s,
  ]);
  const out = cache(
    caches.finish,
    key,
    () => {
      const out = layer(w.w, w.h),
        x = out.getContext("2d"),
        p = { ...m.panel, x: m.panel.x - w.x, y: m.panel.y - w.y };
      x.fillStyle = s.panelColor;
      if (m.effect === "raised") {
        x.shadowColor = "#000000";
        x.shadowBlur = s.shadowBlur * s.intensity;
        x.shadowOffsetX = s.shadowX;
        x.shadowOffsetY = s.shadowY;
      }
      if (m.effect === "neon") {
        x.shadowColor = s.glowColor;
        x.shadowBlur = s.glow * s.intensity;
      }
      shapePath(x, p, "rounded", m.radius);
      x.fill();
      x.shadowBlur = x.shadowOffsetX = x.shadowOffsetY = 0;
      if (m.effect === "inset" || m.effect === "raised") {
        const a = (s.lightAngle * Math.PI) / 180,
          g = x.createLinearGradient(
            p.x,
            p.y,
            p.x + Math.cos(a) * p.w,
            p.y + Math.sin(a) * p.h,
          );
        g.addColorStop(0, m.effect === "inset" ? "#000000" : "#b8c8d2");
        g.addColorStop(1, m.effect === "inset" ? "#8c9eac" : "#000000");
        x.strokeStyle = g;
        x.lineWidth = Math.max(1, Math.round(s.bevel * s.intensity));
        shapePath(
          x,
          crisp(
            {
              x: p.x + 2,
              y: p.y + 2,
              w: Math.max(0, p.w - 4),
              h: Math.max(0, p.h - 4),
            },
            x.lineWidth,
          ),
          "rounded",
          Math.max(0, m.radius - 2),
        );
        x.stroke();
      }
      x.strokeStyle = m.effect === "neon" ? s.glowColor : s.borderColor;
      x.lineWidth = s.borderWidth;
      shapePath(x, crisp(p, s.borderWidth), "rounded", m.radius);
      x.stroke();
      return out;
    },
    64,
  );
  c.drawImage(out, w.x, w.y);
}
function shrink(r, n) {
  return rect(r.x + n, r.y + n, r.w - 2 * n, r.h - 2 * n);
}
export function renderWidget(c, w, m, state, { measureOnly = false } = {}) {
  if (w.hidden) return m;
  const s = m.style,
    plot = m.plot,
    emit = (t, r, size, options = {}) =>
      m.text(t, r, size, { ...options, draw: !measureOnly });
  c.save();
  c.beginPath();
  c.rect(m.outer.x, m.outer.y, m.outer.w, m.outer.h);
  c.clip();
  if (!measureOnly) panel(c, w, m);
  const zone = zones(w, state.vehicle, s),
    zoned = zone.base !== null || zone.steps.length > 0,
    current = zoneColor(zone, state[w.type === "shift" ? "rpm" : w.signal]),
    alarm = ["danger", "flash"].includes(m.warning);
  const color = alarm
    ? m.warning === "flash" && Math.floor(state.time * 6) % 2
      ? s.color
      : s.warningColor
    : (current ??
      (m.warning === "amber" ? AMBER : s.color));
  c.fillStyle = s.textColor;
  c.strokeStyle = color;
  c.lineWidth = w.thickness;
  let caption =
    w.labelMode === "auto" && w.signal
      ? {
          rpm: "ENGINE RPM",
          speed: "SPEED",
          coolant: "COOLANT",
          fuel: "FUEL",
          gLat: "LATERAL G",
          gLong: "LONGITUDINAL G",
          iat: "INTAKE AIR",
          outside: "OUTSIDE",
          trip: "TRIP",
          consumption: "CONSUMPTION",
          power: "POWER",
          torque: "TORQUE",
          throttle: "THROTTLE",
          gear: "GEAR",
          tireP1: "TIRE 1",
          tireP2: "TIRE 2",
          tireP3: "TIRE 3",
          tireP4: "TIRE 4",
          tireT1: "TIRE 1 TEMP",
          tireT2: "TIRE 2 TEMP",
          tireT3: "TIRE 3 TEMP",
          tireT4: "TIRE 4 TEMP",
        }[w.signal]
      : w.label;
  if (
    w.unitPosition === "label" &&
    m.unitLabel &&
    !(caption ?? "").toLowerCase().endsWith(m.unitLabel.toLowerCase())
  )
    caption += " " + m.unitLabel;
  if (
    w.labelPosition !== "hidden" &&
    w.type !== "shape" &&
    w.type !== "label" &&
    w.variant !== "inline"
  ) {
    c.fillStyle = s.captionColor;
    emit(caption, m.caption, s.captionSize, {
      role: "caption",
      minimum: 18,
      align: s.captionAlign,
      weight: s.captionWeight,
    });
  }
  const value =
      m.formatted +
      (w.unitPosition === "value" && m.unitLabel ? " " + m.unitLabel : ""),
    textColor =
      state[w.signal] === null
        ? s.borderColor
        : alarm || current
          ? color
          : m.warning !== "off" && m.warning !== "normal"
            ? color
            : s.textColor;
  c.fillStyle = textColor;
  if (w.unitPosition === "separate") {
    c.fillStyle = s.unitColor;
    emit(m.unitLabel, m.unit, s.unitSize, {
      role: "unit",
      minimum: 12,
      align: s.unitAlign,
      weight: s.unitWeight,
    });
    c.fillStyle = textColor;
  }
  const r = range(w, state.vehicle),
    n = toUnit(state[w.signal], w.signal, r.unit),
    ratio =
      n === null ? 0 : Math.max(0, Math.min(1, (n - r.min) / (r.max - r.min))),
    // Where the session's highest reading sits on the same scale, for the peak marker (null: none to show).
    peakAt = (() => {
      // mpg and km/L are reciprocals of L/100km: their highest reading is the lowest positive native one.
      const p = !w.peakHold || !w.signal ? null
          : w.signal === "consumption" && (r.unit.startsWith("mpg") || r.unit === "km/L") ? state.lows?.consumption : state.peaks?.[w.signal],
        v = Number.isFinite(p) ? toUnit(p, w.signal, r.unit) : null;
      return v === null ? null : Math.max(0, Math.min(1, (v - r.min) / (r.max - r.min)));
    })();
  if (w.type === "label") emit(w.label, m.content, w.size, { minimum: 18 });
  else if (w.type === "shape") {
    if (!measureOnly) {
      c.fillStyle = s.color;
      c.strokeStyle = s.color;
      c.lineWidth = w.thickness;
      if (w.variant === "line") {
        const box = snapRect(shrink(plot, Math.min(10, Math.min(plot.w, plot.h) / 4)));
        let a, b;
        if (w.orientation === "vertical") {
          a = { x: pixel(box.x + box.w / 2, w.thickness), y: box.y };
          b = { x: a.x, y: box.y + box.h };
        } else if (w.orientation === "diagonal") {
          a = { x: box.x, y: box.y + box.h };
          b = { x: box.x + box.w, y: box.y };
        } else if (w.orientation === "custom") {
          a = { x: box.x + box.w * w.startX, y: box.y + box.h * w.startY };
          b = { x: box.x + box.w * w.endX, y: box.y + box.h * w.endY };
        } else {
          a = { x: box.x, y: pixel(box.y + box.h / 2, w.thickness) };
          b = { x: box.x + box.w, y: a.y };
        }
        c.beginPath();
        c.moveTo(a.x, a.y);
        c.lineTo(b.x, b.y);
        c.stroke();
        for (const [kind, p, q] of [
          [w.lineStart, a, b],
          [w.lineEnd, b, a],
        ]) {
          if (kind === "round") {
            c.beginPath();
            c.arc(p.x, p.y, Math.min(6, w.thickness), 0, 7);
            c.fill();
          }
          if (kind === "arrow") {
            const angle = Math.atan2(q.y - p.y, q.x - p.x);
            c.beginPath();
            c.moveTo(p.x, p.y);
            c.lineTo(
              p.x + 10 * Math.cos(angle + 0.5),
              p.y + 10 * Math.sin(angle + 0.5),
            );
            c.lineTo(
              p.x + 10 * Math.cos(angle - 0.5),
              p.y + 10 * Math.sin(angle - 0.5),
            );
            c.closePath();
            c.fill();
          }
        }
      } else if (w.variant === "hazard") {
        // Diagonal hazard stripes across the whole box, in the accent colour (FX.hazard on the car).
        c.save();
        c.beginPath();
        c.rect(m.outer.x, m.outer.y, m.outer.w, m.outer.h);
        c.clip();
        for (let i = -m.outer.h; i < m.outer.w + m.outer.h; i += 14) {
          c.beginPath();
          c.moveTo(m.outer.x + i, m.outer.y + m.outer.h);
          c.lineTo(m.outer.x + i + 7, m.outer.y + m.outer.h);
          c.lineTo(m.outer.x + i + 7 + m.outer.h, m.outer.y);
          c.lineTo(m.outer.x + i + m.outer.h, m.outer.y);
          c.closePath();
          c.fill();
        }
        c.restore();
      } else if (w.variant === "chamfer" || w.variant === "tab") {
        shapePath(c, m.outer, w.variant, m.radius, w.thickness);
        c.fill();
      } else {
        shapePath(c, plot, w.variant, m.radius);
        c.fill();
      }
    }
  } else if (w.type === "number" || w.type === "warning") {
    if (w.type === "warning") {
      c.fillStyle = m.warning === "normal" ? s.borderColor : s.warningColor;
      emit(
        (w.variant === "icon" ? "⚠ " : "") +
          (m.warning === "normal" ? "OK" : w.label),
        plot,
        w.size,
        { minimum: 24 },
      );
    } else if (w.variant === "inline") {
      // Caption on the same line as the value (the built-in 2077 "RPM 4500" / "COOLANT 90°C" rows):
      // the caption keeps its own colour and size, the value takes the rest of the row.
      let box = plot;
      if (w.labelPosition !== "hidden" && caption) {
        c.font = fontString(s.captionWeight, s.captionSize, s.font);
        const capW = Math.min(plot.w * 0.6, Math.ceil(c.measureText(caption).width) + 8);
        c.fillStyle = s.captionColor;
        emit(caption, rect(plot.x, plot.y, capW, plot.h), s.captionSize, {
          role: "caption",
          minimum: Math.min(18, s.captionSize),
          align: "left",
          weight: s.captionWeight,
        });
        box = rect(plot.x + capW, plot.y, plot.w - capW, plot.h);
        c.fillStyle = textColor;
      }
      // Inline rows write the unit tight against the value, like the built-in pages ("90°C", "70%").
      emit(value.replace(" %", "%").replace(" °", "°"), box, w.size, { minimum: Math.min(32, w.size) });
    } else {
      const spark = w.sparkline && plot.h > 70,
        box = spark ? snapRect(rect(plot.x, plot.y, plot.w, plot.h * 0.65)) : plot;
      emit(value, box, w.size, { minimum: 32 });
      if (spark)
        chart(
          c,
          w,
          m,
          state,
          snapRect(rect(plot.x, plot.y + plot.h * 0.75, plot.w, plot.h * 0.25)),
          w.signal,
          r,
          measureOnly,
          false,
        );
    }
  } else if (w.type === "radial") {
    const inside = w.valuePosition === "center",
      g = inside ? plot : snapRect(rect(plot.x, plot.y, plot.w, plot.h * 0.7)),
      // Labels outside the arc need a ring of room, so the arc itself gets smaller.
      outer = w.tickLabels === "outside",
      radius = Math.max(0, Math.min(g.w, g.h) / 2 - 8 - (outer ? 40 : 0)),
      cx = g.x + g.w / 2,
      cy = g.y + g.h / 2,
      start = Math.PI * (1.5 - w.sweep / 360),
      sweep = (w.sweep * Math.PI) / 180,
      // Inside the arc the value sits in the middle, or in the open bottom under a needle.
      valueBox = snapRect(
        !inside
          ? rect(plot.x, plot.y + plot.h * 0.72, plot.w, plot.h * 0.28)
          : w.variant === "needle"
            ? rect(cx - radius * 0.4, cy + radius * 0.36, radius * 0.8, radius * 0.46)
            : rect(cx - radius * 0.5, cy - radius * 0.3, radius * 1.0, radius * 0.6),
      ),
      labelRadius = outer
        ? radius + Math.max(w.thickness, 8) / 2 + 18
        : radius - Math.max(w.thickness, 8) / 2 - 22,
      span = r.max - r.min;
    // Scale marks: every `tickStep` display units when set, otherwise a round automatic count.
    let marks = [];
    if (plot.w >= 160 && plot.h >= 140 && span > 0) {
      if (w.tickStep > 0 && span / w.tickStep <= 24)
        for (let v = r.min; v <= r.max + w.tickStep * 1e-9; v += w.tickStep)
          marks.push(Math.min(v, r.max));
      else {
        const count = niceCount(
          span,
          Math.min(w.ticks, Math.max(2, Math.floor(radius / 26))),
        );
        if (w.ticks > 0)
          marks = Array.from({ length: count + 1 }, (_, k) => r.min + (span * k) / count);
      }
      if (w.sweep === 360 && marks.length > 1) marks.pop();
    }
    if (!measureOnly && radius > 0) {
      c.lineWidth = w.thickness;
      c.strokeStyle = s.color;
      c.globalAlpha = 0.18;
      c.beginPath();
      c.arc(cx, cy, radius, start, start + sweep);
      c.stroke();
      c.globalAlpha = 1;
      // Zone bands (for example amber and red RPM) just inside the track.
      if (zoned) {
        const at = (canonical) => {
            const v = toUnit(canonical, w.signal, r.unit);
            return v === null
              ? null
              : Math.max(0, Math.min(1, (v - r.min) / (r.max - r.min)));
          },
          edges = [
            { from: 0, color: zone.base },
            ...zone.steps.map((step) => ({ from: at(step.at), color: step.color })),
          ].filter((e) => e.from !== null);
        const band = Math.max(3, w.thickness * 0.45);
        c.lineWidth = band;
        edges.forEach((e, i) => {
          const to = i + 1 < edges.length ? edges[i + 1].from : 1;
          if (!e.color || to <= e.from) return;
          c.strokeStyle = e.color;
          c.globalAlpha = 0.85;
          c.beginPath();
          c.arc(
            cx,
            cy,
            Math.max(1, radius - w.thickness / 2 - band / 2 - 2),
            start + sweep * e.from,
            start + sweep * to,
          );
          c.stroke();
        });
        c.globalAlpha = 1;
      }
      if (w.variant === "segmented") {
        c.lineWidth = w.thickness;
        c.strokeStyle = s.color;
        c.globalAlpha = 0.15;
        for (let k = 0; k < w.segments; k++) {
          c.beginPath();
          c.arc(
            cx,
            cy,
            radius,
            start + (sweep * k) / w.segments,
            start + (sweep * (k + 0.72)) / w.segments,
          );
          c.stroke();
        }
        c.globalAlpha = 1;
      }
    }
    // Track, bands, unlit segments, ticks and scale labels stay put: the car draws them once.
    for (const v of marks) {
      const a = start + (sweep * (v - r.min)) / span,
        x = cx + Math.cos(a) * labelRadius,
        y = cy + Math.sin(a) * labelRadius,
        label =
          w.signal === "rpm" && w.abbreviate
            ? v === 0
              ? "0"
              : `${Number((v / 1000).toFixed(1))}k`
            : String(Number(v.toFixed(w.decimals)));
      if (!measureOnly) {
        c.lineWidth = 2;
        c.strokeStyle = s.color;
        c.beginPath();
        c.moveTo(
          cx + Math.cos(a) * (radius - 7),
          cy + Math.sin(a) * (radius - 7),
        );
        c.lineTo(cx + Math.cos(a) * radius, cy + Math.sin(a) * radius);
        c.stroke();
      }
      const box = rect(x - 26, y - 11, 52, 22);
      // A label that would run into the value inside the dial is left out; its tick stays.
      if (containsRect(g, box) && !(inside && !outer && overlaps(box, valueBox))) {
        c.fillStyle = s.textColor;
        emit(label, box, 18, {
          minimum: 14,
          role: "scale",
          align: "center",
        });
      }
    }
    if (!measureOnly && radius > 0) {
      c.lineWidth = w.thickness;
      c.strokeStyle = color;
      if (w.variant === "needle") {
        c.beginPath();
        c.moveTo(cx, cy);
        c.lineTo(
          cx + Math.cos(start + sweep * ratio) * (radius - 10),
          cy + Math.sin(start + sweep * ratio) * (radius - 10),
        );
        c.stroke();
      } else if (w.variant === "segmented") {
        for (let k = 0; k < w.segments && k / w.segments < ratio; k++) {
          c.beginPath();
          c.arc(
            cx,
            cy,
            radius,
            start + (sweep * k) / w.segments,
            start + (sweep * (k + 0.72)) / w.segments,
          );
          c.stroke();
        }
      } else {
        c.beginPath();
        c.arc(cx, cy, radius, start, start + sweep * ratio);
        c.stroke();
      }
    }
    if (!measureOnly && radius > 0 && peakAt !== null) {
      const a = start + sweep * peakAt,
        half = Math.max(w.thickness, 8) / 2 + 3;
      c.lineWidth = 3;
      c.strokeStyle = s.textColor;
      c.beginPath();
      c.moveTo(cx + Math.cos(a) * (radius - half), cy + Math.sin(a) * (radius - half));
      c.lineTo(cx + Math.cos(a) * (radius + half), cy + Math.sin(a) * (radius + half));
      c.stroke();
    }
    c.fillStyle = textColor;
    emit(value, valueBox, w.size, { minimum: 32, align: "center" });
  } else if (w.type === "bar" && (w.variant === "ramp2077" || w.variant === "blocks2077")) {
    // The built-in 2077 bars: slanted blocks filling the whole box. ramp2077 blocks grow taller
    // towards the redline (with 0..8 tick numbers and a rule under an RPM ramp, as on 2077 DRIVE);
    // blocks2077 is the short coolant/fuel block row. Unlit blocks keep the built-in dark tones.
    const box = m.outer,
      n = Math.max(1, w.segments),
      tickArea = w.variant === "ramp2077" && w.signal === "rpm" && box.h > 120 ? 38 : 0,
      rampW = box.w - (tickArea ? 32 : 0),
      rampH = box.h - tickArea,
      base = box.y + rampH,
      step = rampW / n,
      skew = w.variant === "ramp2077" ? Math.min(12, step * 0.8) : Math.min(3, w.gap),
      redAt = (i) =>
        w.signal === "rpm" &&
        r.min + ((r.max - r.min) * (i + 1)) / n > state.vehicle.rpm.red,
      lit =
        w.variant === "ramp2077"
          ? Math.floor(ratio * n + 1e-9)
          : Math.round(ratio * n),
      block = (i) => {
        const h =
            w.variant === "ramp2077"
              ? rampH * (0.2 + 0.8 * Math.pow(n > 1 ? i / (n - 1) : 1, 1.25))
              : rampH,
          x = box.x + i * step;
        c.beginPath();
        c.moveTo(x + skew, base - h);
        c.lineTo(x + skew + step - w.gap, base - h);
        c.lineTo(x + step - w.gap, base);
        c.lineTo(x, base);
        c.closePath();
      };
    if (!measureOnly) {
      c.lineWidth = 1;
      for (let i = 0; i < n; i++) {
        block(i);
        if (i < lit) {
          c.fillStyle = redAt(i) ? s.warningColor : s.color;
          c.fill();
        } else {
          c.fillStyle = redAt(i) ? "#2a0a10" : "#1c1c1a";
          c.strokeStyle = redAt(i) ? "#5a1020" : "#3a3a32";
          c.fill();
          c.stroke();
        }
      }
      if (tickArea) {
        c.strokeStyle = s.color;
        c.globalAlpha = 0.35;
        c.beginPath();
        c.moveTo(box.x, base + 34.5);
        c.lineTo(box.x + rampW, base + 34.5);
        c.stroke();
        c.globalAlpha = 1;
      }
    }
    if (tickArea)
      for (let k = 0; k * 1000 <= r.max; k++) {
        c.fillStyle =
          k >= Math.floor(state.vehicle.rpm.red / 1000) ? s.warningColor : s.color;
        emit(
          String(k),
          rect(box.x + (k * 1000 * rampW) / (r.max - r.min), base + 8, 34, 26),
          22,
          { role: "scale", minimum: 18, align: "left" },
        );
      }
  } else if (w.type === "bar" || w.type === "shift") {
    if (!measureOnly) {
      const count =
          w.type === "bar" && w.variant === "continuous" ? 1 : w.segments,
        vertical = w.orientation === "vertical",
        rpm = state.vehicle.rpm,
        // Shift lights start `shiftLead` rpm before the amber line and fill up to the shift point.
        first = Math.max(0, rpm.amber - (w.type === "shift" ? w.shiftLead : 0)),
        span = Math.max(1, rpm.shift - first),
        fraction =
          w.type === "shift"
            ? Math.max(0, Math.min(1, (state.rpm - first) / span))
            : ratio,
        // Each segment's own colour: a green, amber, red ramp for shift lights, colour zones for bars.
        tint = (i, base, alarmed) => {
          if (count > 1 && !alarmed) {
            if (w.type === "shift" && w.colorRamp) {
              const at = first + (span * (i + 0.5)) / count;
              return at >= rpm.red ? s.warningColor : at >= rpm.amber ? AMBER : GREEN;
            }
            if (w.type === "bar" && zoned)
              return (
                zoneColor(
                  zone,
                  fromUnit(r.min + ((r.max - r.min) * (i + 0.5)) / count, w.signal, r.unit),
                ) ?? s.color
              );
          }
          return base;
        },
        paint = (item) => {
          if (w.variant === "dotted" || w.variant === "led") {
            shapePath(c, item, "circle");
            c.fill();
          } else c.fillRect(item.x, item.y, item.w, item.h);
        };
      // Unlit segments never change (the car draws them once); lit ones go on top.
      if (count > 1) {
        c.globalAlpha = 0.12;
        for (let i = 0; i < count; i++) {
          c.fillStyle = tint(i, s.color, false);
          paint(segmentBox(plot, i, count, w.gap, vertical));
        }
        c.globalAlpha = 1;
      }
      if (!(w.type === "shift" && m.warning === "flash" && Math.floor(state.time * 10) % 2))
        for (let i = 0; i < count && i / count < fraction; i++) {
          const item = segmentBox(plot, i, count, w.gap, vertical);
          if (count === 1) {
            if (vertical) {
              const size = Math.round(item.h * fraction);
              item.y += item.h - size;
              item.h = size;
            } else item.w = Math.round(item.w * fraction);
          }
          c.fillStyle = tint(i, color, alarm);
          paint(item);
        }
      if (w.type === "bar" && peakAt !== null) {
        c.fillStyle = s.textColor;
        if (vertical) c.fillRect(plot.x, Math.round(plot.y + plot.h * (1 - peakAt)) - 1, plot.w, 3);
        else c.fillRect(Math.round(plot.x + plot.w * peakAt) - 1, plot.y, 3, plot.h);
      }
    }
  } else if (w.type === "gmeter") {
    const size = Math.min(plot.w, plot.h),
      g = rect(
        Math.floor(plot.x + (plot.w - size) / 2),
        Math.floor(plot.y + (plot.h - size) / 2),
        size,
        size,
      ),
      cx = g.x + size / 2,
      cy = g.y + size / 2,
      radius = Math.max(0, size / 2 - 8);
    if (!measureOnly) {
      c.strokeStyle = s.color;
      c.lineWidth = 2;
      shapePath(
        c,
        shrink(g, 4),
        w.variant === "rounded" ? "rounded" : w.variant,
      );
      c.stroke();
      if (w.grid) {
        c.save();
        shapePath(
          c,
          shrink(g, 8),
          w.variant === "rounded" ? "rounded" : w.variant,
        );
        c.clip();
        c.globalAlpha = 0.25;
        c.lineWidth = 1;
        c.beginPath();
        c.moveTo(pixel(cx, 1), g.y);
        c.lineTo(pixel(cx, 1), g.y + size);
        c.moveTo(g.x, pixel(cy, 1));
        c.lineTo(g.x + size, pixel(cy, 1));
        c.stroke();
        // Rings every 0.5 g (every 1 g above a 3 g range).
        const step = w.gRange > 3 ? 1 : 0.5;
        for (let ring = step; ring < w.gRange - 1e-9; ring += step)
          dashedCircle(c, cx, cy, ((radius - 5) * ring) / w.gRange, 3, 5);
        c.restore();
      }
    }
    if (w.grid && radius > 60) {
      const step = w.gRange > 3 ? 1 : 0.5;
      c.fillStyle = s.textColor;
      for (let ring = step; ring < w.gRange - 1e-9; ring += step) {
        const offset = ((radius - 5) * ring) / w.gRange;
        if (offset < 28) continue;
        emit(ring.toFixed(1), rect(cx + 3, cy - offset - 1, 34, 16), 14, {
          minimum: 12,
          role: "scale",
        });
      }
    }
    if (!measureOnly) {
      const mark = (sample, alpha) => {
        if (!Number.isFinite(sample.gLat) || !Number.isFinite(sample.gLong))
          return;
        let x = sample.gLat / w.gRange,
          y = sample.gLong / w.gRange;
        const norm =
          w.variant === "rounded"
            ? Math.max(1, Math.abs(x), Math.abs(y))
            : Math.max(1, Math.hypot(x, y) / 0.9);
        x /= norm;
        y /= norm;
        c.globalAlpha = alpha;
        c.fillStyle = color;
        c.beginPath();
        c.arc(
          cx + x * (radius - 5),
          cy + y * (radius - 5),
          alpha === 1 ? 5 : 2,
          0,
          7,
        );
        c.fill();
      };
      // Ten dots over the last three seconds.
      if (w.trail)
        (state.history ?? [])
          .slice(-30)
          .forEach((p, i) => i % 3 === 0 && mark(p, i / 40));
      mark(state, 1);
      c.globalAlpha = 1;
      c.fillStyle = s.textColor;
    }
    if (w.readout && size > 150) {
      const total = Math.hypot(state.gLat ?? 0, state.gLong ?? 0);
      c.fillStyle = s.textColor;
      emit(
        Number.isFinite(state.gLat) ? `${total.toFixed(2)} g` : "—",
        // Top-right corner, except the octagon, whose corner is cut away: there, bottom centre.
        w.variant === "octagon"
          ? rect(cx - size * 0.22, g.y + size * 0.72, size * 0.44, Math.max(24, size * 0.11))
          : rect(g.x + size * 0.55, g.y + 12, size * 0.45 - 16, Math.max(24, size * 0.11)),
        Math.max(22, Math.round(size * 0.09)),
        {
          minimum: 18,
          role: "g readout",
          align: w.variant === "octagon" ? "center" : "right",
        },
      );
    }
    if (Math.hypot(state.gLat ?? 0, state.gLong ?? 0) > w.gRange)
      emit("OVER RANGE", rect(plot.x, plot.y, plot.w, 18), 12, {
        minimum: 10,
        role: "range warning",
        align: "center",
      });
    if (m.footer.h)
      emit(
        `PEAK ${(state.maxG ?? Math.max(0, ...(state.history ?? []).map((p) => Math.hypot(p.gLat ?? 0, p.gLong ?? 0)))).toFixed(2)} g`,
        m.footer,
        14,
        { minimum: 12, role: "footer" },
      );
  } else if (w.type === "history")
    chart(c, w, m, state, plot, w.signal, r, measureOnly, true);
  else if (w.type === "power") {
    chart(
      c,
      w,
      m,
      state,
      plot,
      "power",
      {
        min: 0,
        max: toUnit(w.powerMax, "power", displayUnit("power", state.vehicle)),
        unit: displayUnit("power", state.vehicle),
      },
      measureOnly,
      true,
    );
    {
      c.save();
      c.strokeStyle = "#ffba55";
      chart(
        c,
        w,
        m,
        state,
        plot,
        "torque",
        {
          min: 0,
          max: toUnit(
            w.torqueMax,
            "torque",
            displayUnit("torque", state.vehicle),
          ),
          unit: displayUnit("torque", state.vehicle),
        },
        measureOnly,
        true,
      );
      c.restore();
    }
    c.fillStyle = s.textColor;
    if (m.footer.h)
      emit(
        `${displayUnit("power", state.vehicle)} 0–${toUnit(w.powerMax, "power", displayUnit("power", state.vehicle)).toFixed(0)} / TORQUE ${displayUnit("torque", state.vehicle)} 0–${toUnit(w.torqueMax, "torque", displayUnit("torque", state.vehicle)).toFixed(0)}`,
        m.footer,
        14,
        { minimum: 12, role: "legend" },
      );
  } else if (w.type === "lap") {
    emit(state.lap ?? "—", plot, w.size, { minimum: 32 });
    if (m.footer.h)
      emit(
        `LAST ${state.lastLap ?? "—"} · BEST ${state.bestLap ?? "—"} · Δ ${state.delta ?? "—"}`,
        m.footer,
        14,
        { minimum: 12, role: "lap detail" },
      );
  } else if (w.type === "clock") {
    drawClock(c, w, m, state, emit, measureOnly);
  } else if (w.type === "session") {
    const unit = displayUnit("speed", state.vehicle),
      items = [];
    if (w.showSpeed)
      items.push([
        "TOP SPEED",
        toUnit(state.maxSpeed ?? 0, "speed", unit).toFixed(0),
        unit,
      ]);
    if (w.showRpm)
      items.push(["MAX RPM", String(Math.round(state.maxRpm ?? 0)), ""]);
    if (w.showLaps) items.push(["LAPS", String(state.laps ?? 0), ""]);
    // One card per figure: side by side when the box is wide, stacked when it is tall.
    const across = plot.w >= plot.h * 1.4,
      n = Math.max(1, items.length),
      gap = 8;
    items.forEach(([name, figure, suffix], i) => {
      const card = snapRect(
        across
          ? rect(plot.x + ((plot.w + gap) * i) / n, plot.y, (plot.w + gap) / n - gap, plot.h)
          : rect(plot.x, plot.y + ((plot.h + gap) * i) / n, plot.w, (plot.h + gap) / n - gap),
      );
      if (!measureOnly) {
        c.save();
        c.globalAlpha = 0.35;
        c.strokeStyle = s.borderColor;
        c.lineWidth = 1;
        shapePath(c, crisp(card, 1), "rounded", Math.min(10, m.radius));
        c.stroke();
        c.restore();
      }
      const inner = shrink(card, 8),
        head = Math.round(Math.min(22, inner.h * 0.34));
      c.fillStyle = s.captionColor;
      emit(name, rect(inner.x, inner.y, inner.w, head), 16, {
        minimum: 14,
        role: "session caption",
        weight: s.captionWeight,
      });
      c.fillStyle = s.textColor;
      emit(
        figure + (suffix ? " " + suffix : ""),
        rect(inner.x, inner.y + head, inner.w, inner.h - head),
        Math.min(w.size, 48),
        { minimum: 18, role: "session value" },
      );
    });
  }
  c.restore();
  return m;
}
const CLOCK_DAYS = ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"];
const CYBER_GHOST = "#ff2bd6";
const two = (n) => (n < 10 ? "0" : "") + n;
// The car's custom.js has the same clock rules and drawing; keep them in step (the parity test checks).
// Time and date of a wall-clock time in ms since the epoch (local time).
export function clockText(wall, w) {
  if (!Number.isFinite(wall))
    return { time: "—:——", digits: "—:——", suffix: "", date: "", h: null, m: null, s: null };
  const d = new Date(wall),
    h = d.getHours(),
    h12 = h % 12 === 0 ? 12 : h % 12;
  let digits =
    (w.clockFormat === "12h" ? String(h12) : two(h)) + ":" + two(d.getMinutes());
  if (w.clockSeconds) digits += ":" + two(d.getSeconds());
  const suffix = w.clockFormat === "12h" ? (h < 12 ? "AM" : "PM") : "",
    day = CLOCK_DAYS[d.getDay()],
    date = two(d.getDate()) + "/" + two(d.getMonth() + 1);
  return {
    time: digits + (suffix ? " " + suffix : ""),
    digits,
    suffix,
    date: { off: "", day, date, both: day + " " + date }[w.clockDate] ?? "",
    h,
    m: d.getMinutes(),
    s: d.getSeconds(),
  };
}
// Stopwatch time: M:SS.t below an hour, H:MM:SS from there.
export function watchText(seconds) {
  const tenths = Math.floor(Math.max(0, Number.isFinite(seconds) ? seconds : 0) * 10 + 1e-6),
    all = Math.floor(tenths / 10),
    h = Math.floor(all / 3600),
    m = Math.floor((all % 3600) / 60),
    sec = all % 60;
  return h > 0
    ? h + ":" + two(m) + ":" + two(sec)
    : m + ":" + two(sec) + "." + (tenths % 10);
}
// What a clock instrument shows: its main text, the line under it, and where its hands and progress are (0-1).
export function clockFigures(state, w) {
  if (w.clockMode === "stopwatch") {
    const sec = Number.isFinite(state.stopwatch) ? Math.max(0, state.stopwatch) : 0,
      tenths = Math.floor(sec * 10 + 1e-6),
      main = watchText(sec);
    return {
      main,
      digits: main,
      suffix: "",
      sub: state.stopwatchRunning ? "" : sec > 0 ? "PAUSED" : "TAP TO START",
      date: "",
      hands: [
        { at: (Math.floor(tenths / 600) % 60) / 60, length: 0.5, kind: "hour" },
        { at: (tenths % 600) / 600, length: 0.86, kind: "second" },
      ],
      fraction: (tenths % 600) / 600,
    };
  }
  const t = clockText(state.wall, w),
    known = t.h !== null;
  return {
    main: t.time,
    digits: t.digits,
    suffix: t.suffix,
    sub: "",
    date: t.date,
    hands: !known
      ? []
      : [
          { at: ((t.h % 12) + t.m / 60) / 12, length: 0.5, kind: "hour" },
          { at: (t.m + (w.clockSeconds ? t.s / 60 : 0)) / 60, length: 0.78, kind: "minute" },
          ...(w.clockSeconds ? [{ at: t.s / 60, length: 0.86, kind: "second" }] : []),
        ],
    fraction: !known ? 0 : w.clockSeconds ? t.s / 60 : t.m / 60,
  };
}
// The text under a clock: the date, or the stopwatch state (with its digits under an analog face).
export function clockFooter(w, f) {
  if (w.clockMode === "stopwatch")
    return w.variant === "classic" ? f.main + (f.sub ? " · " + f.sub : "") : f.sub;
  return f.date;
}
// Seven-segment digits: which segments each character lights (a top, b top right, c bottom right, d bottom,
// e bottom left, f top left, g middle).
const SEGMENTS = {
  0: "abcdef", 1: "bc", 2: "abged", 3: "abgcd", 4: "fgbc", 5: "afgcd",
  6: "afgedc", 7: "abc", 8: "abcdefg", 9: "abcdfg", "-": "g", "—": "g", " ": "",
};
const segWidth = (ch) => (ch === ":" || ch === "." ? 0.24 : 0.56);
// Character cells of seven-segment text in `box`: digit height, start and one entry per character.
export function segmentLayout(text, box, size, align) {
  const chars = [...text],
    units = chars.reduce((n, ch) => n + segWidth(ch), 0) + 0.14 * Math.max(0, chars.length - 1),
    dh = Math.floor(Math.min(size * 0.75, box.h - 4, box.w / Math.max(0.01, units)));
  if (dh < 12) return null;
  const total = dh * units,
    x0 = Math.round(
      align === "center"
        ? box.x + (box.w - total) / 2
        : align === "right"
          ? box.x + box.w - total
          : box.x,
    ),
    y0 = Math.round(box.y + (box.h - dh) / 2),
    t = Math.max(2, Math.round(dh * 0.11)),
    cells = [];
  let x = x0;
  for (const ch of chars) {
    cells.push({ ch, x, w: dh * segWidth(ch) });
    x += dh * (segWidth(ch) + 0.14);
  }
  return { dh, y: y0, t, cells, right: x0 + total };
}
function segmentPath(c, x1, y1, x2, y2, t) {
  const h = t / 2;
  c.beginPath();
  if (y1 === y2) {
    c.moveTo(x1, y1);
    c.lineTo(x1 + h, y1 - h);
    c.lineTo(x2 - h, y1 - h);
    c.lineTo(x2, y1);
    c.lineTo(x2 - h, y1 + h);
    c.lineTo(x1 + h, y1 + h);
  } else {
    c.moveTo(x1, y1);
    c.lineTo(x1 + h, y1 + h);
    c.lineTo(x1 + h, y2 - h);
    c.lineTo(x1, y2);
    c.lineTo(x1 - h, y2 - h);
    c.lineTo(x1 - h, y1 + h);
  }
  c.closePath();
  c.fill();
}
// One character: every segment faintly, then the lit ones.
export function segmentChar(c, cell, y, dh, t, color) {
  if (cell.ch === ":" || cell.ch === ".") {
    const x = Math.round(cell.x + cell.w / 2 - t / 2),
      rows = cell.ch === ":" ? [y + dh * 0.3 - t / 2, y + dh * 0.7 - t / 2] : [y + dh - t];
    c.fillStyle = color;
    for (const top of rows) c.fillRect(x, Math.round(top), t, t);
    return;
  }
  const L = cell.x + t / 2,
    R = cell.x + cell.w - t / 2,
    T = y + t / 2,
    M = y + dh / 2,
    B = y + dh - t / 2,
    g = Math.max(1, t * 0.25),
    lines = {
      a: [L + g, T, R - g, T], g: [L + g, M, R - g, M], d: [L + g, B, R - g, B],
      f: [L, T + g, L, M - g], b: [R, T + g, R, M - g], e: [L, M + g, L, B - g], c: [R, M + g, R, B - g],
    },
    lit = SEGMENTS[cell.ch] ?? "";
  c.fillStyle = color;
  c.globalAlpha = 0.12;
  for (const k of "abcdefg") segmentPath(c, ...lines[k], t);
  c.globalAlpha = 1;
  for (const k of lit) segmentPath(c, ...lines[k], t);
}
// Where the parts of a clock go. The same in custom.js.
export function clockGeometry(w, plot) {
  const size = Math.min(plot.w, plot.h),
    face = rect(
      Math.floor(plot.x + (plot.w - size) / 2),
      Math.floor(plot.y + (plot.h - size) / 2),
      size,
      size,
    ),
    strip = plot.h >= 70 ? 10 : 0;
  return {
    cx: face.x + size / 2,
    cy: face.y + size / 2,
    r: Math.max(0, size / 2 - 4),
    strip: strip ? rect(plot.x + 8, plot.y + plot.h - strip, plot.w - 16, strip) : null,
    digits: snapRect(rect(plot.x + 14, plot.y + 8, plot.w - 28, plot.h - 16 - (strip ? strip + 2 : 0))),
    corner: Math.round(Math.min(16, plot.w / 4, plot.h / 4)),
  };
}
function block(c, b) {
  c.beginPath();
  c.moveTo(b.x + 3, b.y);
  c.lineTo(b.x + b.w, b.y);
  c.lineTo(b.x + b.w - 3, b.y + b.h);
  c.lineTo(b.x, b.y + b.h);
  c.closePath();
  c.fill();
}
function drawClock(c, w, m, state, emit, measureOnly) {
  const s = m.style,
    plot = m.plot,
    f = clockFigures(state, w),
    g = clockGeometry(w, plot),
    v = w.variant;
  // Static parts first (the car draws them once), then the live ones.
  if (v === "classic") {
    if (!measureOnly && g.r > 0) {
      c.strokeStyle = s.color;
      c.lineWidth = 2;
      c.beginPath();
      c.arc(g.cx, g.cy, g.r, 0, Math.PI * 2);
      c.stroke();
      for (let k = 0; k < 60; k++) {
        const major = k % 5 === 0;
        if (!major && g.r < 60) continue;
        const a = (k * Math.PI) / 30 - Math.PI / 2,
          len = major ? 10 : 4;
        c.lineWidth = major ? 3 : 1;
        c.globalAlpha = major ? 1 : 0.5;
        c.beginPath();
        c.moveTo(g.cx + Math.cos(a) * (g.r - 4 - len), g.cy + Math.sin(a) * (g.r - 4 - len));
        c.lineTo(g.cx + Math.cos(a) * (g.r - 4), g.cy + Math.sin(a) * (g.r - 4));
        c.stroke();
      }
      c.globalAlpha = 1;
    }
    if (g.r >= 70) {
      c.fillStyle = s.textColor;
      for (const [n, k] of [[12, 0], [3, 1], [6, 2], [9, 3]]) {
        const a = (k * Math.PI) / 2 - Math.PI / 2;
        emit(
          String(n),
          rect(g.cx + Math.cos(a) * (g.r - 30) - 18, g.cy + Math.sin(a) * (g.r - 30) - 11, 36, 22),
          18,
          { minimum: 14, role: "scale", align: "center" },
        );
      }
    }
    if (!measureOnly && g.r > 0) {
      c.lineCap = "round";
      for (const hand of f.hands) {
        const a = hand.at * Math.PI * 2 - Math.PI / 2;
        c.strokeStyle = hand.kind === "second" ? s.warningColor : s.textColor;
        c.lineWidth =
          hand.kind === "hour"
            ? Math.max(3, Math.round(g.r * 0.06))
            : hand.kind === "minute"
              ? Math.max(2, Math.round(g.r * 0.04))
              : 2;
        c.beginPath();
        c.moveTo(g.cx, g.cy);
        c.lineTo(g.cx + Math.cos(a) * g.r * hand.length, g.cy + Math.sin(a) * g.r * hand.length);
        c.stroke();
      }
      c.lineCap = "butt";
      c.fillStyle = s.color;
      c.beginPath();
      c.arc(g.cx, g.cy, Math.max(3, Math.round(g.r * 0.05)), 0, Math.PI * 2);
      c.fill();
    }
  } else if (v === "minimal") {
    if (!measureOnly && g.r > 0) {
      c.strokeStyle = s.color;
      c.lineWidth = 4;
      c.globalAlpha = 0.18;
      c.beginPath();
      c.arc(g.cx, g.cy, g.r - 2, 0, Math.PI * 2);
      c.stroke();
      c.globalAlpha = 1;
      if (f.fraction > 0) {
        c.beginPath();
        c.arc(g.cx, g.cy, g.r - 2, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * f.fraction);
        c.stroke();
      }
    }
    c.fillStyle = s.textColor;
    emit(f.main, snapRect(rect(g.cx - g.r * 0.7, g.cy - g.r * 0.3, g.r * 1.4, g.r * 0.6)), w.size, {
      minimum: 14,
      role: "clock",
      align: "center",
    });
    const line = w.clockMode === "stopwatch" ? f.sub : f.date;
    if (line && g.r >= 50)
      emit(line, snapRect(rect(g.cx - g.r * 0.6, g.cy + g.r * 0.34, g.r * 1.2, 22)), 16, {
        minimum: 12,
        role: "clock date",
        align: "center",
      });
  } else if (v === "sporty") {
    const box = f.suffix ? rect(plot.x, plot.y, plot.w - 44, plot.h) : plot,
      lay = segmentLayout(f.digits, box, w.size, s.align);
    if (lay) {
      if (!measureOnly)
        for (const cell of lay.cells) segmentChar(c, cell, lay.y, lay.dh, lay.t, s.color);
      if (f.suffix) {
        c.fillStyle = s.color;
        emit(f.suffix, rect(lay.right + 6, lay.y, 40, Math.min(24, lay.dh)), 18, {
          minimum: 12,
          role: "clock suffix",
          align: "left",
        });
      }
    } else {
      c.fillStyle = s.color;
      emit(f.main, plot, w.size, { minimum: 18, role: "clock" });
    }
  } else if (v === "cyberpunk") {
    if (!measureOnly) {
      const k = g.corner,
        x1 = pixel(plot.x, 2),
        y1 = pixel(plot.y, 2),
        x2 = pixel(plot.x + plot.w, 2),
        y2 = pixel(plot.y + plot.h, 2);
      c.strokeStyle = s.color;
      c.lineWidth = 2;
      c.beginPath();
      c.moveTo(x1, y1 + k); c.lineTo(x1, y1); c.lineTo(x1 + k, y1);
      c.moveTo(x2 - k, y1); c.lineTo(x2, y1); c.lineTo(x2, y1 + k);
      c.moveTo(x2, y2 - k); c.lineTo(x2, y2); c.lineTo(x2 - k, y2);
      c.moveTo(x1 + k, y2); c.lineTo(x1, y2); c.lineTo(x1, y2 - k);
      c.stroke();
      if (g.strip) {
        c.fillStyle = s.color;
        c.globalAlpha = 0.15;
        for (let i = 0; i < 12; i++) block(c, segmentBox(g.strip, i, 12, 4, false));
        c.globalAlpha = 1;
      }
    }
    c.fillStyle = CYBER_GHOST;
    c.globalAlpha = 0.75;
    emit(f.main, rect(g.digits.x - 3, g.digits.y, g.digits.w, g.digits.h), w.size, {
      minimum: 18,
      role: "clock ghost",
    });
    c.globalAlpha = 1;
    c.fillStyle = s.textColor;
    emit(f.main, g.digits, w.size, { minimum: 18, role: "clock" });
    if (!measureOnly && g.strip) {
      c.fillStyle = s.color;
      const lit = Math.floor(f.fraction * 12 + 1e-9);
      for (let i = 0; i < lit; i++) block(c, segmentBox(g.strip, i, 12, 4, false));
    }
  } else {
    c.fillStyle = s.textColor;
    emit(f.main, plot, w.size, { minimum: 18, role: "clock" });
  }
  const foot = clockFooter(w, f);
  if (m.footer.h && foot) {
    c.fillStyle = v === "sporty" || v === "cyberpunk" ? s.color : s.textColor;
    emit(v === "cyberpunk" ? "// " + foot : foot, m.footer, 18, { minimum: 14, role: "clock date" });
  }
}
function overlaps(a, b) {
  return a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
}
function containsRect(a, b) {
  return (
    b.x >= a.x && b.y >= a.y && b.x + b.w <= a.x + a.w && b.y + b.h <= a.y + a.h
  );
}
function chart(c, w, m, state, box, signal, bounds, measureOnly, axes) {
  const dual = w.type === "power",
    // Axis labels get up to 48 px, less on small charts so they stay inside the instrument.
    lw = Math.round(Math.min(48, Math.max(20, box.w * 0.2))),
    graph = axes
      ? rect(
          box.x + lw + 4,
          box.y + 10,
          Math.max(1, box.w - (dual ? 2 * lw + 8 : lw + 4)),
          Math.max(1, box.h - 38),
        )
      : box;
  const right = dual && signal === "torque",
    labelX = right ? graph.x + graph.w + 4 : box.x,
    bottom = graph.y + graph.h;
  if (axes) {
    c.fillStyle = m.style.textColor;
    m.text(bounds.max.toFixed(0), rect(labelX, box.y, lw, 20), 16, {
      minimum: 12,
      role: "axis",
      draw: !measureOnly,
    });
    m.text(
      bounds.min.toFixed(0),
      rect(labelX, graph.y + graph.h - 18, lw, 20),
      16,
      { minimum: 12, role: "axis", draw: !measureOnly },
    );
    if (!right)
      m.text(
        `${w.window}s · ${bounds.unit}`,
        rect(graph.x, box.y + box.h - 22, graph.w, 22),
        16,
        { minimum: 12, role: "time axis", draw: !measureOnly },
      );
  }
  if (measureOnly) return;
  c.lineWidth = 2;
  if (w.grid && !right) {
    c.strokeStyle = m.style.color;
    c.globalAlpha = 0.15;
    for (let i = 0; i <= 4; i++) {
      const y = Math.round(graph.y + (graph.h * i) / 4);
      c.beginPath();
      c.moveTo(graph.x, y);
      c.lineTo(graph.x + graph.w, y);
      c.stroke();
    }
    c.globalAlpha = 1;
  }
  c.strokeStyle = right ? "#ffba55" : m.style.color;
  const samples = (state.history ?? []).filter(
      (s) => s.time >= state.time - w.window,
    ),
    stride = Math.max(1, Math.ceil(samples.length / graph.w)), // never more than one point a pixel
    segments = [];
  let current = [];
  for (let k = 0; k < samples.length; k += stride) {
    const sample = samples[k],
      n = toUnit(sample[signal], signal, bounds.unit);
    if (n === null) {
      if (current.length) segments.push(current);
      current = [];
      continue;
    }
    current.push({
      x:
        graph.x +
        ((sample.time - (state.time - w.window)) / w.window) * graph.w,
      // Held inside the graph, so the car needs no clip region.
      y: Math.max(
        graph.y,
        Math.min(
          bottom,
          bottom - ((n - bounds.min) / (bounds.max - bounds.min)) * graph.h,
        ),
      ),
    });
  }
  if (current.length) segments.push(current);
  for (const segment of segments) {
    c.beginPath();
    segment.forEach((p, i) => (i ? c.lineTo(p.x, p.y) : c.moveTo(p.x, p.y)));
    c.stroke();
    if (w.variant === "area") {
      c.lineTo(segment.at(-1).x, bottom);
      c.lineTo(segment[0].x, bottom);
      c.closePath();
      c.globalAlpha = 0.15;
      c.fillStyle = m.style.color;
      c.fill();
      c.globalAlpha = 1;
    }
  }
}
export function render(
  c,
  theme,
  page,
  assets,
  state,
  { mode = "night", guides = false, selection = [], issues = [] } = {},
) {
  theme = pageTheme(theme, page);
  drawBackground(
    c,
    mode === "day"
      ? (page.dayBackground ?? theme.dayBackground ?? theme.background)
      : (page.background ?? theme.background),
    assets,
    mode,
  );
  const measurements = [];
  for (const w of page.widgets) {
    if (w.hidden) continue;
    const m = measurement(c, w, theme, state, mode);
    renderWidget(c, w, m, state);
    measurements.push(m);
  }
  if (state.speed === null && state.rpm === null) {
    c.fillStyle = "#080d16";
    c.fillRect(250, 205, 300, 70);
    c.fillStyle = "#ffba55";
    c.font = "bold 24px Arial";
    c.textAlign = "center";
    c.fillText("NO DATA", 400, 248);
  }
  if (guides) {
    c.save();
    for (const w of page.widgets) {
      if (
        !selection.includes(w.id) &&
        !issues.some((i) => i.widgetIds.includes(w.id))
      )
        continue;
      c.strokeStyle = selection.includes(w.id) ? "#ffffff" : "#ff657a";
      c.setLineDash(selection.includes(w.id) ? [] : [5, 4]);
      c.lineWidth = 1;
      c.strokeRect(w.x, w.y, w.w, w.h);
      if (selection.includes(w.id)) {
        c.fillStyle = "#ffffff";
        c.fillRect(w.x + w.w - 8, w.y + w.h - 8, 8, 8);
      }
    }
    c.restore();
  }
  return measurements;
}
export const cacheStats = () =>
  Object.fromEntries(Object.entries(caches).map(([k, v]) => [k, v.size]));

export async function prepareAssets(assets) {
  await Promise.all(
    Object.values(assets).map((asset) => {
      const i = image(asset);
      return i.complete && i.naturalWidth ? Promise.resolve() : i.decode();
    }),
  );
}
