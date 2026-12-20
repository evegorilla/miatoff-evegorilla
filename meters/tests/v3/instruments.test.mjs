// SPDX-License-Identifier: GPL-3.0-or-later
// Newer instrument options: old documents keep their look, colour zones, starters and the simulator.
import test from "node:test";
import assert from "node:assert/strict";
import * as M from "../../designer/v3/model.mjs";
import { Simulator } from "../../designer/v3/simulation.mjs";

const newer = ["valuePosition", "zones", "shiftLead", "colorRamp", "readout"];

test("documents saved before the newer options keep their original appearance", () => {
  const project = M.defaults();
  for (const w of project.themes[0].pages.flatMap((p) => p.widgets))
    for (const key of newer) delete w[key];
  const migrated = M.validate(M.migrate(project));
  for (const w of migrated.themes[0].pages.flatMap((p) => p.widgets)) {
    assert.equal(w.valuePosition, "below");
    assert.deepEqual(w.zones, { mode: "off", base: null, steps: [] });
    assert.equal(w.shiftLead, 0);
    assert.equal(w.colorRamp, false);
    assert.equal(w.readout, false);
  }
  // Values that are present survive migration unchanged.
  const current = M.defaults(),
    dial = current.themes[0].pages[0].widgets[0];
  dial.zones = { mode: "custom", base: "#3355ff", steps: [{ at: 5000, color: "#ff0000" }] };
  assert.deepEqual(M.migrate(current).themes[0].pages[0].widgets[0].zones, dial.zones);
});

test("new instruments use the newer options", () => {
  const w = M.widget("radial");
  assert.equal(w.valuePosition, "center");
  assert.equal(w.zones.mode, "auto");
  assert.equal(M.widget("shift").colorRamp, true);
  assert.equal(M.widget("shift").shiftLead, 1500);
  assert.equal(M.widget("gmeter").readout, true);
});

test("automatic colour zones follow the vehicle RPM and reading thresholds", () => {
  const v = M.vehicle(),
    style = { ...M.defaultStyle, warningColor: "#ff0000" },
    rpm = Object.assign(M.widget("radial"), { signal: "rpm" }),
    zone = M.zones(rpm, v, style);
  assert.deepEqual(zone.steps.map((s) => s.at), [v.rpm.amber, v.rpm.red]);
  assert.equal(M.zoneColor(zone, v.rpm.amber - 1), null);
  assert.equal(M.zoneColor(zone, v.rpm.amber), "#ffba55");
  assert.equal(M.zoneColor(zone, v.rpm.red + 10), "#ff0000");
  assert.equal(M.zoneColor(zone, null), null);
  const fuel = M.zones(Object.assign(M.widget("number"), { signal: "fuel" }), v, style);
  assert.equal(M.zoneColor(fuel, 5), "#ff0000", "low fuel is coloured");
  assert.equal(M.zoneColor(fuel, 50), null, "normal fuel uses the normal colour");
  const off = M.zones(Object.assign(M.widget("number"), { zones: { mode: "off", base: null, steps: [] } }), v, style);
  assert.deepEqual(off, { base: null, steps: [] });
});

test("custom colour zones are validated", () => {
  const bad = (zones) => {
    const p = M.defaults();
    p.themes[0].pages[0].widgets[0].zones = zones;
    assert.throws(() => M.validate(p), /Colour zones/);
  };
  bad({ mode: "custom", base: null, steps: [{ at: 10, color: "#ff0000" }, { at: 5, color: "#00ff00" }] });
  bad({ mode: "custom", base: "red", steps: [] });
  bad({ mode: "custom", base: null, steps: Array.from({ length: 5 }, (_, i) => ({ at: i, color: "#ffffff" })) });
  bad({ mode: "sometimes", base: null, steps: [] });
  const ok = M.defaults();
  ok.themes[0].pages[0].widgets[0].zones = {
    mode: "custom",
    base: "#3355ff",
    steps: [{ at: 4000, color: null }, { at: 6500, color: "#ff0000" }],
  };
  M.validate(ok);
});

test("every starter has its own valid layout without overlaps or undersized instruments", () => {
  const layouts = new Set();
  for (const name of M.names) {
    const p = M.defaults(),
      t = M.starter(name);
    p.themes = [t];
    p.initialTheme = t.id;
    M.validate(p);
    layouts.add(JSON.stringify(t.pages.map((pg) => pg.widgets.map((w) => [w.type, w.x, w.y, w.w, w.h]))));
    for (const pg of t.pages)
      pg.widgets.forEach((w, i) => {
        const [mw, mh] = M.registry[w.type].minSize;
        // Tire temperature sits small inside its pressure box (declared overlap), and the 2077 DRIVE
        // clone keeps the built-in page's small rows (block bars, footer readouts) at their real size.
        const tireTemp = /^tireT/.test(w.signal ?? "");
        const clone2077 = pg.name === "2077 DRIVE";
        assert.ok(tireTemp || clone2077 || (w.w >= mw && w.h >= mh), `${name} ${pg.name} ${w.type} is undersized`);
        for (const other of pg.widgets.slice(i + 1)) {
          const exempt = pg.overlaps.some(
            (o) => (o.a === w.id && o.b === other.id) || (o.a === other.id && o.b === w.id),
          );
          assert.ok(exempt || !M.intersects(w, other), `${name} ${pg.name}: ${w.type} overlaps ${other.type}`);
        }
      });
  }
  assert.equal(layouts.size, M.names.length, "each starter has a different layout");
  for (const font of M.fonts) assert.equal(typeof font, "string");
});

test("simulated acceleration keeps speed, RPM and gear consistent with the gearing", () => {
  const v = M.vehicle(),
    s = new Simulator();
  s.setScenario("acceleration");
  s.running = true;
  for (let i = 0; i < 40; i++) {
    s.step(0.25, v);
    const st = s.state,
      perKmh = (v.ratios[st.gear - 1] * v.finalDrive * 60) / (v.circumference * 3.6);
    assert.ok(Math.abs(st.rpm - st.speed * perKmh) < 1, `gear ${st.gear}: ${st.speed} km/h at ${st.rpm} rpm`);
    assert.ok(st.rpm <= v.rpm.shift + 1);
  }
});

test("dial scale labels can sit outside the arc with a chosen step", () => {
  const w = M.widget("radial");
  assert.equal(w.tickLabels, "inside");
  assert.equal(w.tickStep, 0, "automatic by default");
  const p = M.defaults(),
    dial = p.themes[0].pages[0].widgets[0];
  Object.assign(dial, { tickLabels: "outside", tickStep: 1000 });
  M.validate(p);
  for (const [key, value] of [
    ["tickLabels", "around"],
    ["tickStep", -1],
    ["tickStep", "1000"],
  ]) {
    const bad = M.clone(p);
    bad.themes[0].pages[0].widgets[0][key] = value;
    assert.throws(() => M.validate(bad), /scale/i);
  }
});

test("clock instrument: defaults, validation and text", async () => {
  const w = M.widget("clock");
  assert.equal(w.signal, null);
  assert.equal(w.variant, "modern");
  assert.deepEqual(M.registry.clock.variants, ["modern", "classic", "sporty", "minimal", "cyberpunk"]);
  assert.equal(w.clockMode, "time");
  assert.equal(w.clockFormat, "24h");
  assert.equal(w.clockSeconds, false);
  assert.equal(w.clockDate, "off");
  const bad = (change) => {
    const p = M.defaults();
    p.themes[0].pages[0].widgets.push(Object.assign(M.widget("clock"), change));
    assert.throws(() => M.validate(p), /clock/i);
  };
  bad({ clockFormat: "36h" });
  bad({ clockDate: "month" });
  bad({ clockSeconds: "yes" });
  bad({ clockMode: "timer" });
  // A saved page that predates the clock options still loads (the options come from the defaults).
  const old = M.widget("clock");
  for (const key of ["clockFormat", "clockSeconds", "clockDate"]) delete old[key];
  assert.equal(M.normalizeWidget(old, M.vehicle(), false).clockFormat, "24h");

  const { clockText } = await import("../../designer/v3/renderer.mjs");
  const at = (h, m, s) => new Date(2026, 11, 9, h, m, s).getTime(); // Wed 9 Dec 2026
  assert.equal(clockText(at(15, 4, 7), w).time, "15:04");
  assert.equal(clockText(at(15, 4, 7), w).date, "");
  assert.equal(clockText(at(15, 4, 7), { ...w, clockFormat: "12h" }).digits, "3:04");
  assert.equal(clockText(at(15, 4, 7), { ...w, clockFormat: "12h" }).suffix, "PM");
  assert.equal(clockText(at(15, 4, 7), { ...w, clockSeconds: true }).time, "15:04:07");
  assert.equal(clockText(at(0, 5, 0), { ...w, clockFormat: "12h" }).time, "12:05 AM");
  assert.equal(clockText(at(12, 0, 0), { ...w, clockFormat: "12h" }).time, "12:00 PM");
  assert.equal(clockText(at(15, 4, 7), { ...w, clockFormat: "12h" }).time, "3:04 PM");
  assert.equal(clockText(at(9, 0, 0), { ...w, clockDate: "day" }).date, "WED");
  assert.equal(clockText(at(9, 0, 0), { ...w, clockDate: "date" }).date, "09/12");
  assert.equal(clockText(at(9, 0, 0), { ...w, clockDate: "both" }).date, "WED 09/12");
  assert.equal(clockText(NaN, w).time, "—:——");
});

test("stopwatch: text, figures and the simulator's start, pause and reset", async () => {
  const { watchText, clockFigures } = await import("../../designer/v3/renderer.mjs");
  assert.equal(watchText(0), "0:00.0");
  assert.equal(watchText(83.47), "1:23.4");
  assert.equal(watchText(599.99), "9:59.9");
  assert.equal(watchText(3725.2), "1:02:05");
  assert.equal(watchText(null), "0:00.0");
  const w = Object.assign(M.widget("clock"), { clockMode: "stopwatch" });
  assert.equal(clockFigures({ stopwatch: 0, stopwatchRunning: false }, w).sub, "TAP TO START");
  assert.equal(clockFigures({ stopwatch: 12, stopwatchRunning: false }, w).sub, "PAUSED");
  const running = clockFigures({ stopwatch: 15, stopwatchRunning: true }, w);
  assert.equal(running.sub, "");
  assert.equal(running.fraction, 0.25);
  // Classic face: the time-of-day hands, and a second hand only with seconds on.
  const time = M.widget("clock"), wall = new Date(2026, 11, 9, 3, 30, 15).getTime();
  assert.deepEqual(clockFigures({ wall }, time).hands.map((h) => h.kind), ["hour", "minute"]);
  assert.equal(clockFigures({ wall }, time).hands[1].at, 0.5);
  assert.equal(clockFigures({ wall }, { ...time, clockSeconds: true }).hands.length, 3);
  assert.deepEqual(clockFigures({}, time).hands, []);

  const sim = new Simulator();
  const v = M.vehicle();
  sim.running = true;
  sim.step(0, v, { force: true });
  assert.equal(sim.state.stopwatch, 0);
  sim.toggleStopwatch();
  sim.step(2, v, { force: true });
  const first = sim.state.stopwatch;
  assert.ok(first > 0 && sim.state.stopwatchRunning);
  sim.toggleStopwatch();
  sim.step(2, v, { force: true });
  assert.equal(sim.state.stopwatch, first, "a paused stopwatch keeps its time");
  assert.equal(sim.state.stopwatchRunning, false);
  sim.resetStopwatch();
  sim.step(0, v, { force: true });
  assert.equal(sim.state.stopwatch, 0);
});
