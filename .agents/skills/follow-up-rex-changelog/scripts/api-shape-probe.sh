#!/usr/bin/env bash
# api-shape-probe.sh <channel> <version> <downloadUrl> <sha256> <port> <evidence-dir>
# REX_PROBE_FS=1 lets the server touch files, which the file browser block needs; the server then
# still sees only its temporary HOME. VELO_REVISION names the revision Velo announces (default 37).
#
# Runs api-shape-probe.py against an isolated server of one Rex channel: downloads the Linux
# tarball, checks its sha256, starts the server with its own HOME, XDG_RUNTIME_DIR and state
# directory, runs the probe, and stops the server. Start, probe and stop happen inside this one
# call, and the temporary directory goes with it. Nothing here touches a server anyone else uses.
#
# The server's PID comes from the listener, never from $!: in this harness $! is not the PID of
# the program that a `( ... ) &` subshell execs (measured 2026-12-20). A server that holds
# sessions does not stop on its own, so the stop waits for the process to end and fails unless the
# port is closed afterwards.
set -euo pipefail

channel=$1 version=$2 url=$3 sha=$4 port=$5 out=$6
work=$(mktemp -d /tmp/rex-shape-XXXXXXXX)
srv=""
log() { echo "$(date -u +%H:%M:%SZ) $*"; }

stop_server() {
  [ -n "$srv" ] || return 0
  kill "$srv" 2>/dev/null || true
  for _ in $(seq 1 40); do
    kill -0 "$srv" 2>/dev/null || break
    sleep 0.25
  done
  if kill -0 "$srv" 2>/dev/null; then
    log "server $srv did not end after TERM; sending KILL"
    kill -9 "$srv" 2>/dev/null || true
    sleep 0.5
  fi
  if ss -ltn 2>/dev/null | grep -qE "[:.]$port\b"; then
    log "ERROR: port $port still has a listener"
    return 1
  fi
  srv=""
  log "server stopped, port $port closed"
}

cleanup() {
  stop_server || true
  rm -rf "$work"
}
trap cleanup EXIT

if ss -ltn 2>/dev/null | grep -qE "[:.]$port\b"; then
  echo "port $port is in use; choose another" >&2
  exit 3
fi

curl -fsSL --max-time 600 -o "$work/rex.tar.gz" "$url"
echo "$sha  $work/rex.tar.gz" | sha256sum -c - | sed "s#$work#<temp>#"
mkdir "$work/unpack"
tar -xzf "$work/rex.tar.gz" -C "$work/unpack"
bin="$work/unpack/rex"
mkdir -m 700 "$work/home" "$work/run" "$work/state"
: > "$work/init.lua"
fsflag="--no-fs"
[ "${REX_PROBE_FS:-0}" = "1" ] && fsflag=""
(
  cd "$work"
  exec env -i PATH=/usr/bin:/bin HOME="$work/home" XDG_RUNTIME_DIR="$work/run" "$bin" server run \
    --listen "http://127.0.0.1:$port" --allow-anonymous --state-dir "$work/state" \
    --config "$work/init.lua" $fsflag
) > "$work/server.log" 2>&1 &

ready=""
for _ in $(seq 1 150); do
  if curl -fsS --max-time 5 "http://127.0.0.1:$port/llms.txt" -o /dev/null 2>/dev/null; then
    ready=1
    break
  fi
  sleep 0.4
done
if [ -z "$ready" ]; then
  echo "server did not answer on 127.0.0.1:$port" >&2
  tail -n 40 "$work/server.log" >&2
  exit 5
fi
srv=$(ss -ltnp 2>/dev/null | grep -E "[:.]$port\b" | grep -oE 'pid=[0-9]+' | head -1 | cut -d= -f2)
[ -n "$srv" ] || { echo "no listener PID found for port $port" >&2; exit 6; }
log "server up (pid $srv): $(env -i PATH=/usr/bin:/bin HOME="$work/home" "$bin" version | tr '\n' ';')"

dest="$out/api-shape${REX_PROBE_FS:+-fs}"
mkdir -p "$dest"
set +e
python3 -I "$(dirname "$0")/api-shape-probe.py" "http://127.0.0.1:$port" "$dest"
rc=$?
set -e
log "probe exit=$rc"
tail -n 15 "$work/server.log" > "$dest/server-log-tail.txt" 2>/dev/null || true
stop_server
exit "$rc"
