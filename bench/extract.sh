#!/bin/bash
# Extract one target with codegraph-java.
# Usage: bench/extract.sh <target> [jar]
#   target = petclinic | fineract | thingsboard | shopizer
#   jar    = path of the codegraph-java jar (default ../target/codegraph-java-0.1.0.jar)
# Writes out/<target>-graph.json, out/<target>-extract.log (stderr, with the Quality line), out/<target>-extract.time (wall seconds).
# The project is only read. Nothing in it is built or run.
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && (pwd -W 2>/dev/null || pwd))"
name="${1:?usage: extract.sh <target> [jar]}"
JAR="${2:-${CODEGRAPH_JAVA_JAR:-$HERE/../target/codegraph-java-0.1.0.jar}}"
# The target list is in targets.js; read the fields with node.
eval "$(node -e "
const {TARGETS}=require('$HERE/targets.js');const t=TARGETS['$name'];
if(!t||t.verifyOnly){console.error('unknown target $name');process.exit(1)}
console.log('ROOT='+JSON.stringify(t.clone)+'; PRODUCT='+JSON.stringify(t.product)+'; SOURCE='+JSON.stringify(t.source)+'; GRAPH='+JSON.stringify(t.graph));
")" || exit 2
OUT="$(dirname "$GRAPH")"
mkdir -p "$OUT"
[ -f "$JAR" ] || { echo "jar not found: $JAR" >&2; exit 3; }
s=$(date +%s)
java ${JAVA_OPTS:--Xmx4g} -jar "$JAR" "$ROOT" --out "$GRAPH" --product "$PRODUCT" --source "$SOURCE" --verbose > "$OUT/$name-extract.stdout" 2> "$OUT/$name-extract.log"
code=$?
e=$(date +%s)
echo "exit=$code seconds=$((e-s))" > "$OUT/$name-extract.time"
echo "$name: exit=$code seconds=$((e-s)) $(grep -h '^Quality:' "$OUT/$name-extract.log" | tail -1)"
exit $code
