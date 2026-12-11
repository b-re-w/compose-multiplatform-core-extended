#!/usr/bin/env bash
# Self-test of the handoff gate (handoff-gate.sh), run by the extended-window-windows-shared
# workflow before the probe steps that use it.
#
# handoff_gate_run <kind> <log>: 0 within the limit, 1 over it, 2 when the log names no Windows
# build or has no handoff judge line. Below build 22000 a states run may show 1 wrong frame at 1
# wrong handoff (README, "What remains below build 22000"); from build 22000, and in a 30 ms
# run, none.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
. "$here/handoff-gate.sh"

dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT

failures=0
# write_log <name> <build or "none"> <wrong frames> <handoff interval of each wrong frame>...
write_log() {
  local name=$1 build=$2 wrong=$3 to
  shift 3
  {
    echo 'compose-rust: dcomp: one path: every size change, drag steps included, painted into the redirection surface'
    if [ "$build" != none ]; then
      printf 'compose-rust: dcomp: ahead commit lead %s ms before the next composition (build %s)\r\n' \
        "$([ "$build" -lt 22000 ] && echo 0 || echo 8)" "$build"
    fi
    for to in "$@"; do
      printf 'probe: HANDOFF frame 30 phase maximise at 840813.3 ms, handoff to the visual %s ms: picture x 0-631 y 0-471\r\n' "$to"
    done
    printf 'probe: handoff judge: 26 handoffs (to the redirection surface 13, to the visual 13), 26 frames at them, %s wrong (to the redirection surface 0, to the visual %s)\r\n' \
      "$wrong" "$wrong"
  } > "$dir/$name"
}
expect() { # <want status> <kind> <log name>
  local want=$1 got=0
  handoff_gate_run "$2" "$dir/$3" > /dev/null || got=$?
  if [ "$got" != "$want" ]; then
    echo "handoff_gate_run $2 $3: wanted $want, got $got" >&2
    failures=$((failures + 1))
  fi
}

# Build 20348 (Server 2022): none passes, 1 wrong frame at 1 handoff passes (fork-419's runs).
write_log b20348-0 20348 0
expect 0 states b20348-0
write_log b20348-1 20348 1 840752.2-840797.7
expect 0 states b20348-1
# 2 wrong frames fail, at 2 handoffs or at the same one.
write_log b20348-2 20348 2 840752.2-840797.7 841752.2-841797.7
expect 1 states b20348-2
write_log b20348-2-one 20348 2 840752.2-840797.7 840752.2-840797.7
expect 1 states b20348-2-one
# Build 21999 is still below 22000.
write_log b21999-1 21999 1 840752.2-840797.7
expect 0 states b21999-1
# A 30 ms run keeps no allowance on any build.
expect 1 30ms b20348-1
expect 0 30ms b20348-0
# Build 26100 (Server 2025) and build 22000: none passes, 1 fails.
write_log b26100-0 26100 0
expect 0 states b26100-0
write_log b26100-1 26100 1 840752.2-840797.7
expect 1 states b26100-1
write_log b22000-1 22000 1 840752.2-840797.7
expect 1 states b22000-1
# A log that names no build, or build 0, cannot pass.
write_log none-0 none 0
expect 2 states none-0
write_log b0-0 0 0
expect 2 states b0-0
# A log with no handoff judge line cannot pass.
printf 'compose-rust: dcomp: ahead commit lead 0 ms before the next composition (build 20348)\r\n' > "$dir/no-judge"
expect 2 states no-judge
# A missing log cannot pass.
expect 2 states missing

# The build is the one the window logged.
got=$(handoff_build "$dir/b26100-1")
if [ "$got" != 26100 ]; then
  echo "handoff_build: wanted 26100, got '$got'" >&2
  failures=$((failures + 1))
fi

if [ "$failures" -ne 0 ]; then
  echo "handoff gate self-test: $failures failed" >&2
  exit 1
fi
echo "handoff gate self-test: ok"
