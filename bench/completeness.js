'use strict';
/**
 * Completeness proof. Run: node bench/completeness.js [target ...]
 * For each target: 10 hubs for get_callers and 10 endpoints for get_callees, depth 3, with and without tests.
 * The tool answer (all pages) must equal a separate plain reference walk. The check code is the .NET one (language neutral);
 * only the target picker is local. See scripts/bench/completeness.js in the CodeGraph repo for the five checks.
 */
const fs = require('fs');
const { target, readGraph, loadStore, outFile, namesFromArgs, CG } = require('./lib');
const { pickTargets } = require('./pick-targets');
const { checkOne } = require(`${CG}/scripts/bench/completeness`);

async function main() {
  const names = namesFromArgs(process.argv.slice(2));
  let all = 0, good = 0;
  for (const name of names) {
    const t = target(name);
    const graph = readGraph(t);
    const { store, tools } = await loadStore(graph, { indexed: true });
    const { hubs, endpoints } = pickTargets(t, graph, 10, 10);
    const rows = [];
    for (const [list, tool, direction] of [[hubs, tools.get_callers, 'callers'], [endpoints, tools.get_callees, 'callees']]) {
      for (const x of list) {
        const root = (await store.getNode(x.id, {}))[0];
        for (const includeTests of [false, true]) {
          const r = await checkOne(store, tool, root, direction, 3, includeTests);
          rows.push({ target: `${x.cls.split('.').pop()}.${x.name}`, direction, includeTests, ...r });
          all++; if (r.ok) good++;
          if (!r.ok) console.log(`  FAIL ${name} ${x.name} ${direction} tests=${includeTests}: ${r.problems.slice(0, 3).join('; ')}`);
        }
      }
    }
    const targets = new Set(rows.map((r) => r.target + r.direction)).size;
    const summary = { targets, queries: rows.length, ok: rows.filter((r) => r.ok).length, membersChecked: rows.reduce((a, r) => a + r.total, 0), multiPage: rows.filter((r) => r.pages > 1).length, withHubs: rows.filter((r) => r.hubs > 0).length, entryOverPage: rows.filter((r) => r.entryOverPage).length };
    console.log(name, JSON.stringify(summary));
    fs.writeFileSync(outFile(t, 'completeness.json'), JSON.stringify({ repo: name, summary, rows }, null, 1));
  }
  console.log(`completeness: ${good} of ${all} queries equal to the reference walk`);
  if (good !== all) process.exit(1);
}
main().catch((e) => { console.error(e); process.exit(1); });
