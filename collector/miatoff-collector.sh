#!/bin/sh
# MiatOff collector: live vehicle data for the MiatOff Meters page (docs/13).
#
# Fast (6-10 Hz): listens to the broadcast D-Bus signals of Mazda's vehicle
#   bus service (com.jci.vbs.vdt, com.jci.vbs.bcm) with Mazda's own
#   dbus-monitor. Listening takes no lock and touches no smdb.
# Slow (every SLOW_S seconds): one `smdb-read -n vdm_vdt_current_data` for the
#   values that are not on D-Bus (temperatures, yaw rate, brake pressure,
#   fuel level).
# TPMS (every TPMS_S seconds, optional): tire pressure/temperature from the
#   CPDAY10 bridge app (bridge/ in this repo) over Wi-Fi, serving
#   Field=value lines at /live.txt on port 8765. Two topologies: the unit
#   joins the phone hotspot (bridge at the gateway, usually 192.168.43.1),
#   or the phone joins the unit's own CarPlay AP (no Wi-Fi client mode on
#   some markets; the bridge then has a DHCP address, found via the ARP
#   table). Absent bridge or Wi-Fi just leaves the tire tiles at '--'.
#
# Output: $OUT_DIR/live.txt, one "Field=value" per line with raw values and the
# smdb field names, rewritten in place with LiveSeq as the last line. Fields
# only on D-Bus keep their D-Bus member name. LiveSeq counts the writes, so a
# reader can see when the data stops, and a read that does not end with the
# LiveSeq line caught a write halfway: readers skip it.
#
# smdb safety: smdb is guarded by one named POSIX semaphore per namespace,
# without recovery. A killed smdb-read can leave it locked, after which the
# unit resets itself (docs/13). So: at most one smdb-read at a time, never a
# timeout, and the collector never signals smdb-read. Stopping the collector
# lets a running smdb-read finish on its own.
#
# Target: BusyBox 1.19 ash/awk on Mazda Connect 74.00.324. Nothing is written
# outside $OUT_DIR (tmpfs).
#
# SPDX-License-Identifier: GPL-3.0-or-later

OUT_DIR="${MO_OUT_DIR:-/tmp/miatoff}"
BUS="${MO_BUS:-unix:path=/tmp/dbus_service_socket}"
DBUS_MONITOR="${MO_DBUS_MONITOR:-/usr/bin/dbus-monitor}"
SMDB_READ="${MO_SMDB_READ:-/jci/bin/smdb-read}"
SLOW_S="${MO_SLOW_S:-10}"
ONESHOT="${MO_ONESHOT:-0}"              # test hook: one slow sweep, one monitor run
RESTART_S="${MO_RESTART_S:-2}"          # pause before dbus-monitor is started again
FLUSH_EVERY="${MO_FLUSH_EVERY:-30}"    # also write after this many signals without speed
# Slow fields per smdb namespace: "namespace:field,field,...". One smdb-read
# per namespace per round, one after the other.
SLOW_SOURCES="vdm_vdt_current_data:EngClnt_Te_Actl,DR_IntakeAirTemp,Out-CarTemperature,YawRate,BrakePressure,FuelGaugePosition,DR_Slope vdm:PID_Drv1Dstnc_curr,Drv1AvlFuelE"
TPMS_URL="${MO_TPMS_URL:-}"              # set: fetch only this URL; empty: discover (below)
TPMS_S="${MO_TPMS_S:-2}"
ARP_FILE="${MO_ARP_FILE:-/proc/net/arp}" # test hook; AP clients show up here
TPMS_HOST=                               # last bridge host that answered
WGET="${MO_WGET:-wget}"

LIVE="$OUT_DIR/live.txt"
SLOW="$OUT_DIR/slow.txt"
TPMS="$OUT_DIR/tpms.txt"
SLOW_RAW="$OUT_DIR/slow.raw"
PIDFILE="$OUT_DIR/collector.pid"
LOG="$OUT_DIR/collector.log"
FIFO="$OUT_DIR/dbus.fifo"
SLOW_PID=
TPMS_PID=
MON_PID=
AWK_PID=
RESTARTS=0
LOG_RESTARTS=5

log() { printf '%s\n' "[collector $(cut -d' ' -f1 /proc/uptime 2>/dev/null)] $*" >> "$LOG"; }

# One smdb-read per namespace, in the foreground of this loop, never killed.
# Without -e smdb-read prints every entry as "Name (type, size): value".
slow_round() {
    local src ns fields
    [ -x "$SMDB_READ" ] || return 0
    : > "$SLOW.tmp"
    for src in $SLOW_SOURCES; do
        ns=${src%%:*}
        fields=${src#*:}
        "$SMDB_READ" -n "$ns" > "$SLOW_RAW" 2>/dev/null
        awk -v want="$fields" '
            BEGIN { n = split(want, a, ","); for (i = 1; i <= n; i++) w[a[i]] = 1 }
            ($1 in w) && index($0, ": ") { v = $0; sub(/^[^:]*: */, "", v); print $1 "=" v }
        ' "$SLOW_RAW" >> "$SLOW.tmp"
    done
    mv -f "$SLOW.tmp" "$SLOW"
    rm -f "$SLOW_RAW"
}

slow_loop() {
    # Untrapped TERM ends this subshell; a running smdb-read is its child and
    # is not signalled, so it finishes and exits on its own.
    while :; do
        slow_round
        sleep "$SLOW_S"
    done
}

# One fetch from the TPMS bridge; only TireP1-4/TireT1-4 lines are kept, so a
# stray or hostile answer cannot inject other fields. On failure the old
# file is dropped: stale tire values are worse than '--'.
tpms_fetch() {   # $1 = URL; success leaves the filtered lines in $TPMS.tmp
    "$WGET" -q -T 2 -O - "$1" 2>/dev/null | \
        awk '/^Tire[PT][1-4]=-?[0-9]+(\.[0-9]+)?$/ { print }' > "$TPMS.tmp" && [ -s "$TPMS.tmp" ]
}

tpms_round() {
    local host seen=" " tried=0
    if [ -n "$TPMS_URL" ]; then
        if tpms_fetch "$TPMS_URL"; then mv -f "$TPMS.tmp" "$TPMS"; else rm -f "$TPMS.tmp" "$TPMS"; fi
        return 0
    fi
    # Discover: last host that answered, the phone-hotspot gateway, then
    # every complete ARP entry (the phone on the unit's CarPlay AP; the
    # iPhone is there too and simply refuses the connection). Capped so a
    # busy network cannot stretch the round.
    for host in $TPMS_HOST 192.168.43.1 \
            $(awk 'NR > 1 && $3 != "0x0" && $4 != "00:00:00:00:00:00" { print $1 }' "$ARP_FILE" 2>/dev/null); do
        case "$seen" in *" $host "*) continue ;; esac
        seen="$seen$host "
        tried=$((tried + 1))
        [ "$tried" -le 8 ] || break
        if tpms_fetch "http://$host:8765/live.txt"; then
            TPMS_HOST=$host
            mv -f "$TPMS.tmp" "$TPMS"
            return 0
        fi
    done
    TPMS_HOST=
    rm -f "$TPMS.tmp" "$TPMS"
}

tpms_loop() {
    while :; do
        tpms_round
        sleep "$TPMS_S"
    done
}

# dbus-monitor text -> live.txt. Values of the last signal of each kind are
# kept; the file is rewritten on every vehicle-speed signal (~10 Hz) or after
# FLUSH_EVERY other signals, with slow.txt appended.
#
# dbus-monitor writes into a fifo and awk reads it, both in the background with
# their own pids, so stop() can end the pipeline: killing dbus-monitor gives awk
# an end of input, it flushes and exits.
fast_pipeline() {
    local errto="$LOG"
    [ "$RESTARTS" -lt "$LOG_RESTARTS" ] || errto=/dev/null      # keep collector.log (tmpfs) small
    rm -f "$FIFO"
    mkfifo "$FIFO" || return 1
    "$DBUS_MONITOR" --address "$BUS" \
        "type='signal',interface='com.jci.vbs.vdt'" \
        "type='signal',interface='com.jci.vbs.bcm'" >"$FIFO" 2>>"$errto" &
    MON_PID=$!
    fast_awk < "$FIFO" &
    AWK_PID=$!
    wait "$AWK_PID"
    [ -z "$MON_PID" ] || kill "$MON_PID" 2>/dev/null     # awk ended first: do not leave the monitor behind
    MON_PID=
    AWK_PID=
    rm -f "$FIFO"
}

fast_awk() {
    awk -v out="$LIVE" -v slow="$SLOW" -v tpms="$TPMS" -v every="$FLUSH_EVERY" '
        # Rewritten in place, LiveSeq last. No tmp + mv: that forked sh and mv
        # about 10 times a second, and at nice 5 next to a busy Opera the
        # collector then fell seconds behind the D-Bus stream (docs/15).
        function flush(   k, line) {
            seq++
            since = 0
            printf "" > out
            for (k in val) printf "%s=%s\n", k, val[k] > out
            while ((getline line < slow) > 0) print line > out
            close(slow)
            while ((getline line < tpms) > 0) print line > out
            close(tpms)
            printf "LiveSeq=%d\n", seq > out
            close(out)
        }
        BEGIN {
            # D-Bus member -> smdb field name the Meters page knows.
            map["Veh_V_ActlEng"] = "VehicleSpeed"
            map["EngAout_N_Actl"] = "EngineSpeed"
            map["ApedPos_Pc_ActlArb"] = "AccelPedalPosition"
            map["VehLong_A_Actl"] = "LongitudinalAccelerometer"
            map["Lateral_Acceleration"] = "LateralAcceleration"
            map["OdoCount"] = "Odocount"
            ok["com.jci.vbs.vdt"] = 1
            ok["com.jci.vbs.bcm"] = 1
        }
        /^signal / {
            iface = $0; sub(/.*interface=/, "", iface); sub(/;.*/, "", iface)
            member = $0; sub(/.*member=/, "", member)
            name = (member in map) ? map[member] : member
            # Only the two vehicle interfaces; no diagnostics, DTCs, timers or NMEA text.
            if (!(iface in ok) || member ~ /(Diag|DTC|PASCD|GlobalRealTime|Total_Distance)/) name = ""
            n = 0
            since++
            next
        }
        name != "" && $1 ~ /^(byte|boolean|u?int(16|32|64)|double)$/ {
            n++
            if (member == "WheelSpeedNotification") {
                # struct (qqqqqqt): counter, status, four wheels, timestamp; wheel order unknown.
                if (n == 1) val["WheelSpeedSeq"] = $2
                else if (n >= 3 && n <= 6) val["WheelSpeed" (n - 2)] = $2
            } else if (n == 1) {
                val[name] = $2
            } else {
                next
            }
            any = 1
            if ((member == "Veh_V_ActlEng" && n == 1) || since >= every) flush()
        }
        END { if (any) flush() }
    '
}

stop() {
    trap '' TERM INT HUP
    log "stopping"
    [ -z "$MON_PID" ] || kill "$MON_PID" 2>/dev/null         # awk then sees end of input, flushes, exits
    [ -z "$SLOW_PID" ] || kill "$SLOW_PID" 2>/dev/null       # the loop only, never smdb-read
    [ -z "$TPMS_PID" ] || kill "$TPMS_PID" 2>/dev/null
    [ -z "$AWK_PID" ] || wait "$AWK_PID" 2>/dev/null
    rm -f "$PIDFILE" "$SLOW.tmp" "$TPMS.tmp" "$FIFO"
    exit 0
}

mkdir -p "$OUT_DIR" || exit 1
old=$(cat "$PIDFILE" 2>/dev/null)
if [ -n "$old" ] && [ "$old" != "$$" ] && kill -0 "$old" 2>/dev/null && \
    tr '\000' ' ' < "/proc/$old/cmdline" 2>/dev/null | grep -q 'miatoff-collector'; then
    exit 0      # already running
fi
echo $$ > "$PIDFILE"
renice -n 5 -p $$ >/dev/null 2>&1 || true
log "started (bus $BUS, slow every ${SLOW_S}s)"

if [ "$ONESHOT" = 1 ]; then
    slow_round
    tpms_round
    fast_pipeline
    rm -f "$PIDFILE"
    exit 0
fi

trap stop TERM INT HUP
slow_loop &
SLOW_PID=$!
tpms_loop &
TPMS_PID=$!
while :; do
    fast_pipeline
    RESTARTS=$((RESTARTS + 1))
    # collector.log lives in tmpfs: only the first restarts are written.
    if [ "$RESTARTS" -le "$LOG_RESTARTS" ]; then
        log "dbus-monitor ended; restarting in ${RESTART_S} s"
    elif [ "$RESTARTS" -eq $((LOG_RESTARTS + 1)) ]; then
        log "dbus-monitor keeps ending; further restarts are not logged"
    fi
    sleep "$RESTART_S" &
    wait $!
done
