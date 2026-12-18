#!/bin/bash
# Full benchmark: survey, then for each target extract + graph stats + tool run + completeness + token baseline + precision, then the report.
# Usage: bench/run-all.sh [jar] [target ...]      (default: all four targets)
# A failed step does not stop the run. Every step exit code goes to out/run-all.status. The script exits 1 if any step failed.
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && (pwd -W 2>/dev/null || pwd))"
JAR="${1:-${CODEGRAPH_JAVA_JAR:-$HERE/../target/codegraph-java-0.1.0.jar}}"
shift 2>/dev/null
TARGETS=("$@"); [ ${#TARGETS[@]} -eq 0 ] && TARGETS=(petclinic fineract thingsboard shopizer)
OUT="${BENCH_OUT:-$HERE/../../bench-java/out}"
mkdir -p "$OUT"; : > "$OUT/run-all.status"
FAIL=0
step() { # step <target> <name> <command...>
  local t="$1" n="$2"; shift 2
  "$@" > "$OUT/$t-$n.out" 2>&1; local c=$?
  echo "$t $n exit=$c" | tee -a "$OUT/run-all.status"
  [ $c -ne 0 ] && FAIL=1
  return 0
}
node "$HERE/survey.js" "${TARGETS[@]}" > "$OUT/survey.out" 2>&1 || { echo "survey failed" | tee -a "$OUT/run-all.status"; FAIL=1; }
node "$HERE/check-questions.js" "${TARGETS[@]}" > "$OUT/check-questions.out" 2>&1; echo "all check-questions exit=$?" | tee -a "$OUT/run-all.status"
for t in "${TARGETS[@]}"; do
  echo "== $t"
  step "$t" extract bash "$HERE/extract.sh" "$t" "$JAR"
  if [ ! -s "$OUT/$t-graph.json" ]; then echo "$t: no graph, skip the measurements" | tee -a "$OUT/run-all.status"; FAIL=1; continue; fi
  step "$t" stats node "$HERE/graph-stats.js" "$t"
  step "$t" tools node "$HERE/run-tools.js" "$t"
  step "$t" completeness node "$HERE/completeness.js" "$t"
  step "$t" tokens node "$HERE/token-baseline.js" "$t"
  step "$t" precision node "$HERE/precision.js" "$OUT/$t-graph.json" "$(node "$HERE/clone-path.js" "$t")" --out "$OUT/$t-precision.json"
done
node "$HERE/make-report.js" "${TARGETS[@]}" > "$HERE/RESULTS.md" 2> "$OUT/make-report.err" || { echo "make-report failed" | tee -a "$OUT/run-all.status"; FAIL=1; }
echo "report: $HERE/RESULTS.md"
cat "$OUT/run-all.status"
exit $FAIL
