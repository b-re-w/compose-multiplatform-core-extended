# The handoff gate on one states run of the resize probe (README, "What remains below build
# 22000", #319). Sourced by the workflow and by handoff-gate-test.sh.
#
# handoff_build <log>
#   Prints the Windows build the window logged for itself ("compose-rust: dcomp: ahead commit
#   lead ... (build N)", from RtlGetVersion on the machine that ran it), or nothing.
handoff_build() {
  { tr -d '\r' < "$1"; } 2>/dev/null |
    sed -nE 's/.*compose-rust: dcomp: ahead commit lead .* \(build ([0-9]+)\).*/\1/p' | sed -n 1p || true
}

# handoff_gate_run <kind> <log>
#   <kind> is "states" (a states run) or "30ms" (a states run with 30 ms frames). Prints one
#   line. Below build 22000 a states run may show at most 1 wrong frame at its handoffs and at
#   most 1 wrong handoff (the measured residual of Server 2022 and Windows 10); from build 22000,
#   and for a 30 ms run on any build, none. Returns 0 within the limit, 1 over it, 2 when the log
#   names no build (or build 0) or has no handoff judge line, so a run that cannot be placed or
#   judged does not pass.
handoff_gate_run() {
  local kind=$1 log=$2 build wrong handoffs limit=0
  build=$(handoff_build "$log")
  case "$build" in
    ''|*[!0-9]*|0) echo "handoff gate: $log names no Windows build"; return 2 ;;
  esac
  wrong=$(tr -d '\r' < "$log" | sed -nE 's/.*probe: handoff judge: .*, ([0-9]+) wrong \(.*/\1/p' | sed -n 1p || true)
  if [ -z "$wrong" ]; then
    echo "handoff gate: $log has no handoff judge line"
    return 2
  fi
  # A wrong handoff is one handoff (its interval) with at least one wrong frame at it.
  handoffs=$(tr -d '\r' < "$log" | sed -nE 's/.*probe: HANDOFF frame .*, (handoff to the .* ms):.*/\1/p' | sort -u | grep -c . || true)
  if [ "$kind" = states ] && [ "$build" -lt 22000 ]; then
    limit=1
  fi
  local line="handoff gate: $log (build $build, $kind): $wrong wrong frames at $handoffs wrong handoffs (limit $limit and $limit)"
  if [ "$wrong" -le "$limit" ] && [ "$handoffs" -le "$limit" ]; then
    echo "$line"
    return 0
  fi
  echo "$line, over it"
  return 1
}
