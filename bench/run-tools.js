'use strict';
/**
 * Tool size and latency. Run: node bench/run-tools.js <target> [--raw]
 * Loads the graph into the memory store (one chunk), picks 5 hubs and 5 endpoints, runs the tools, writes out/<target>-tools.json.
 * Default: hash-indexed memory store. --raw: stock memory store (O(E) scan per node).
 * A flag marks every answer that is empty, an error, a throw, or over 8000 tokens.
 */
const fs = require('fs');
const { target, profile, readGraph, loadStore, outFile } = require('./lib');
const { pickTargets } = require('./pick-targets');

const now = () => Number(process.hrtime.bigint()) / 1e6;

async function main() {
  const name = process.argv[2];
  const raw = process.argv.includes('--raw');
  const t = target(name);
  const P = profile(t);
  const graph = readGraph(t);
  const t0 = now();
  const { tools } = await loadStore(graph, { indexed: !raw });
  const loadMs = now() - t0;
  const { hubs, endpoints } = pickTargets(t, graph, 5, 5);
  const rows = [];
  const run = async (tool, label, args, expectNonEmpty = true) => {
    const t1 = now();
    let r, thrown = null;
    try { r = await tools[tool](args); } catch (e) { thrown = e.message; }
    const ms = now() - t1;
    const row = { tool, target: label, ms: Math.round(ms * 10) / 10 };
    if (thrown) { row.error = thrown; row.flag = 'THROWN'; }
    else {
      row.success = r.success; row.answerTokens = r.answerTokens;
      const d = r.data;
      const inLayers = (x) => x.layers.reduce((a, l) => a + (l.classes ? l.classes.reduce((b, c) => b + c.members.length, 0) : l.members.length), 0);
      row.items = Array.isArray(d) ? d.length : d && d.layers ? inLayers(d) : d && d.path ? d.path.reduce((a, l) => a + l.members.length, 0) : undefined;
      if (d && d.total !== undefined) { row.total = d.total; row.tests = d.tests; row.hubs = d.hubsTotal || 0; row.truncated = d.truncated; }
      if (!r.success) { row.error = r.error; row.flag = 'ERROR'; }
      else if (expectNonEmpty && row.items === 0) row.flag = 'EMPTY';
      if (r.answerTokens > 8000) row.flag = (row.flag ? row.flag + ',' : '') + 'OVER8000';
    }
    rows.push(row);
    return r;
  };
  const shortName = (x) => `${x.cls.split('.').pop()}.${x.name}`;
  for (const x of [...hubs, ...endpoints]) {
    const label = shortName(x);
    await run('find_method', label, { name_or_partial: P.searchName(x) });
    await run('get_callers', label, { method_id: x.id, depth: 3 }, x.directCallers !== undefined);
    await run('get_callees', label, { method_id: x.id, depth: 3 }, x.directCallees !== undefined);
  }
  // Feature words from controller class names.
  const ctrl = graph.nodes.filter((n) => P.endpointLayers.includes(n.layer) && n.kind === 'Type' && P.controllerTypeRe.test(n.name) && !/Test/.test(n.file));
  const freq = new Map();
  for (const c of ctrl) { const w = c.name.replace(P.featureSuffix, ''); if (w.length >= 4) freq.set(w, (freq.get(w) || 0) + 1); }
  const feat = [...freq.keys()].slice(0, 3);
  for (const w of feat) {
    await run('get_feature_stack', w, { feature: w });
    await run('get_db_footprint', `feature:${w}`, { feature: w }, false);
  }
  for (const x of endpoints.slice(0, 3)) await run('get_db_footprint', shortName(x), { method_id: x.id }, false);
  const keys = [];
  for (const c of graph.commits) for (const k of c.issueKeys || []) if (!keys.includes(k)) keys.push(k);
  const issueNote = keys.length ? null : 'no keys';
  for (const k of keys.slice(0, 3)) await run('get_issue_impact', k, { issue_key: k });
  const out = { repo: name, mode: raw ? 'raw-memory-store' : 'indexed-memory-store', loadMs: Math.round(loadMs), targets: { hubs, endpoints }, featureWords: feat, issueKeysSeen: keys.length, issueNote, rows };
  fs.writeFileSync(outFile(t, `tools${raw ? '-raw' : ''}.json`), JSON.stringify(out, null, 2));
  const byTool = {};
  for (const r of rows) (byTool[r.tool] = byTool[r.tool] || []).push(r);
  console.log(`${name} (${out.mode}) load ${out.loadMs} ms`);
  for (const [tool, rs] of Object.entries(byTool)) {
    const ms = rs.map((r) => r.ms).sort((a, b) => a - b);
    const tk = rs.map((r) => r.answerTokens || 0).sort((a, b) => a - b);
    console.log(`  ${tool.padEnd(18)} n=${rs.length} ms median ${ms[ms.length >> 1]} max ${ms[ms.length - 1]} | tokens median ${tk[tk.length >> 1]} max ${tk[tk.length - 1]}`);
  }
  const flags = rows.filter((r) => r.flag);
  console.log(`  flags: ${flags.length}`);
  for (const f of flags) console.log(`   ${f.flag} ${f.tool} ${f.target} ${f.error || ''} tokens=${f.answerTokens}`);
  if (flags.some((f) => /OVER8000|THROWN/.test(f.flag))) process.exitCode = 2;
}
main().catch((e) => { console.error(e); process.exit(1); });
