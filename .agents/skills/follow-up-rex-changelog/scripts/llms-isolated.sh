#!/usr/bin/env bash
# llms-isolated.sh <channel> <version> <downloadUrl> <sha256> <port> <evidence-dir>
#
# Measures one Rex server channel from its own binary, never from a server that is already
# running: downloads the Linux tarball, checks its sha256, prints `rex version`, lists the
# archive, starts an isolated server with its own HOME, XDG_RUNTIME_DIR and state directory, and
# saves /llms.txt. The server is started, polled, read and stopped inside this one call, and the
# temporary directory goes with it. Nothing here touches the production server on this machine.
#
# The server's PID comes from the listener, never from $!: in this harness $! is not the PID of
# the program that a `( ... ) &` subshell execs (measured 2026-12-20). The stop waits for the
# process to end and fails unless the port is closed afterwards.
set -euo pipefail

channel=$1 version=$2 url=$3 sha=$4 port=$5 out=$6
work=$(mktemp -d /tmp/rex-iso-XXXXXXXX)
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
echo "$sha  $work/rex.tar.gz" | sha256sum -c - | sed "s#$work#<temp>#" | tee "$out/sha256-$channel.txt"
tar -tzf "$work/rex.tar.gz" > "$out/tarball-$channel.txt"
mkdir "$work/unpack"
tar -xzf "$work/rex.tar.gz" -C "$work/unpack"
bin="$work/unpack/rex"
[ -x "$bin" ] || { echo "no rex binary in the archive" >&2; exit 4; }

mkdir -m 700 "$work/home" "$work/run" "$work/state"
: > "$work/init.lua"
isolated() { env -i PATH=/usr/bin:/bin HOME="$work/home" XDG_RUNTIME_DIR="$work/run" "$@"; }
isolated "$bin" version > "$out/version-$channel.txt" 2>&1 || cat "$out/version-$channel.txt"
cat "$out/version-$channel.txt"

(
  cd "$work"
  exec env -i PATH=/usr/bin:/bin HOME="$work/home" XDG_RUNTIME_DIR="$work/run" "$bin" server run \
    --listen "http://127.0.0.1:$port" --allow-anonymous --state-dir "$work/state" \
    --config "$work/init.lua" --no-fs
) > "$work/server.log" 2>&1 &

got=""
for _ in $(seq 1 150); do
  if curl -fsS --max-time 5 "http://127.0.0.1:$port/llms.txt" -o "$out/llms-$channel-$version.txt" 2>/dev/null; then
    got=1
    break
  fi
  sleep 0.4
done
if [ -z "$got" ]; then
  echo "server did not answer on 127.0.0.1:$port" >&2
  tail -n 40 "$work/server.log" >&2
  exit 5
fi
srv=$(ss -ltnp 2>/dev/null | grep -E "[:.]$port\b" | grep -oE 'pid=[0-9]+' | head -1 | cut -d= -f2)
[ -n "$srv" ] || { echo "no listener PID found for port $port" >&2; exit 6; }
head -n 12 "$work/server.log" > "$out/server-log-head-$channel.txt" 2>/dev/null || true
stop_server
wc -c "$out/llms-$channel-$version.txt"
grep -c '^### `' "$out/llms-$channel-$version.txt" | sed 's/^/methods: /'
