'use strict';
/**
 * Token baseline. Run: node bench/token-baseline.js <target>
 * For 10 "who calls X" and 10 "what does X call" questions, compares what a grep-based agent reads in the real clone
 * with the answerTokens of the CodeGraph tool result. Tokens = characters / 4. Source files = the profile extension (.java for Java).
 * who calls X (depth 3): baseline files = files containing X + files containing the names of the depth-1 and depth-2 callers.
 *   strict: substring grep, whole files. realistic: first 400 lines of each file. targeted: files with a call-shaped match.
 * what does X call (depth 3): baseline files = file of X + file of every callee definition at depth 1..3.
 */
const fs = require('fs');
const path = require('path');
const { target, profile, readGraph, loadStore, outFile, median, mean, CG } = require('./lib');
const { pickTargets, pickFair } = require('./pick-targets');
const { FLOW_EDGES } = require(`${CG}/src/tools/walk`);

/** The plain breadth-first walk (flow edges, 100 members, tests included). It defines which files the grep agent must read. */
async function oldWalk(store, root, depth, direction) {
  const out = [];
  const visited = new Set([root.id]);
  let frontier = [root.id];
  for (let level = 1; level <= depth && frontier.length && out.length < 100; level++) {
    const rows = await store.getNeighbors(frontier, direction, root.sourceId, FLOW_EDGES);
    const next = [];
    for (const r of rows) {
      if (r.edgeType === 'joins' || !FLOW_EDGES.includes(r.edgeType) || visited.has(r.node.id)) continue;
      visited.add(r.node.id);
      out.push({ name: r.node.name, cls: r.node.cls, filePath: r.node.file, depth: level });
      next.push(r.node.id);
      if (out.length >= 100) break;
    }
    frontier = next;
  }
  return out;
}

function walk(dir, P, out = []) {
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    if (e.isDirectory()) { if (!P.skipDirs.has(e.name)) walk(path.join(dir, e.name), P, out); }
    else if (P.ext.test(e.name)) out.push(path.join(dir, e.name));
  }
  return out;
}

function buildIndex(root, P) {
  const files = new Map();
  for (const f of walk(root, P)) {
    let text; try { text = fs.readFileSync(f, 'utf8'); } catch { continue; }
    const rel = path.relative(root, f).split(path.sep).join('/');
    const lines = text.split('\n');
    const head = lines.length > 400 ? lines.slice(0, 400).join('\n') : text;
    files.set(rel, { text, fullChars: text.length, headChars: head.length });
  }
  return files;
}

function makeSearch(files) {
  const strictCache = new Map(), tgtCache = new Map();
  const strict = (name) => {
    if (strictCache.has(name)) return strictCache.get(name);
    const hit = new Set();
    for (const [p, f] of files) if (f.text.includes(name)) hit.add(p);
    strictCache.set(name, hit); return hit;
  };
  const targeted = (name) => {
    if (tgtCache.has(name)) return tgtCache.get(name);
    const re = new RegExp('\\b' + name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + '\\s*[(<]');
    const hit = new Set();
    for (const p of strict(name)) if (re.test(files.get(p).text)) hit.add(p);
    tgtCache.set(name, hit); return hit;
  };
  return { strict, targeted };
}

const sumChars = (files, set, key) => { let c = 0; for (const p of set) { const f = files.get(p); if (f) c += f[key]; } return c; };
const tok = (c) => Math.ceil(c / 4);

async function main() {
  const name = process.argv[2];
  const t = target(name);
  const P = profile(t);
  const graph = readGraph(t);
  const { tools, store } = await loadStore(graph, { indexed: true });
  const t0 = Date.now();
  const files = buildIndex(t.clone, P);
  const search = makeSearch(files);
  let repoChars = 0; for (const f of files.values()) repoChars += f.fullChars;
  console.log(`${name}: ${files.size} source files, ${tok(repoChars)} tokens in clone; indexed in ${Date.now() - t0} ms`);
  const { hubs, endpoints } = pickTargets(t, graph, 10, 10);
  const callerQs = [], calleeQs = [];
  const sname = (n) => P.searchName(n);

  const callerQuestion = async (x, sink) => {
    const r = await tools.get_callers({ method_id: x.id, depth: 3 });
    const label = `${x.cls.split('.').pop()}.${x.name}`;
    if (!r.success) { sink.push({ q: label, error: r.error }); return; }
    const byDepth = { 1: new Set(), 2: new Set() };
    const old = await oldWalk(store, (await store.getNode(x.id, {}))[0], 3, 'callers');
    for (const n of old) if (n.depth <= 2) byDepth[n.depth].add(sname(n));
    const names1 = [...byDepth[1]], names2 = [...byDepth[2]];
    const setStrict = new Set(search.strict(x.name)), setTgt = new Set(search.targeted(x.name));
    for (const n of [...names1, ...names2]) {
      if (n.length < 3) return;
      for (const p of search.strict(n)) setStrict.add(p);
      for (const p of search.targeted(n)) setTgt.add(p);
    }
    const cg = r.answerTokens;
    const strict = tok(sumChars(files, setStrict, 'fullChars'));
    const realistic = tok(sumChars(files, setStrict, 'headChars'));
    const targeted = tok(sumChars(files, setTgt, 'fullChars'));
    sink.push({ q: label, directCallers: x.directCallers, callersFound: old.length, callersTotal: r.data.total, callersShown: r.data.shown, filesStrict: setStrict.size, filesTargeted: setTgt.size, cg, strict, realistic, targeted, ratioStrict: strict / cg, ratioRealistic: realistic / cg, ratioTargeted: targeted / cg });
  }

  for (const x of hubs) await callerQuestion(x, callerQs);

  for (const x of endpoints) {
    const r = await tools.get_callees({ method_id: x.id, depth: 3 });
    const label = `${x.cls.split('.').pop()}.${x.name}`;
    if (!r.success) { calleeQs.push({ q: label, error: r.error }); continue; }
    const set = new Set([x.file]);
    const oldC = await oldWalk(store, (await store.getNode(x.id, {}))[0], 3, 'callees');
    for (const n of oldC) if (n.filePath) set.add(n.filePath);
    const missing = [...set].filter((p) => !files.has(p)).length;
    const cg = r.answerTokens;
    const strict = tok(sumChars(files, set, 'fullChars'));
    const realistic = tok(sumChars(files, set, 'headChars'));
    calleeQs.push({ q: label, calleesFound: oldC.length, calleesTotal: r.data.total, calleesShown: r.data.shown, filesStrict: set.size, filesNotInIndex: missing, cg, strict, realistic, targeted: strict, ratioStrict: strict / cg, ratioRealistic: realistic / cg, ratioTargeted: strict / cg });
  }

  const agg = (qs, key) => { const v = qs.filter((q) => !q.error).map((q) => q[key]); return { median: median(v), mean: mean(v), n: v.length }; };
  const summary = {};
  for (const [kind, qs] of [['callers', callerQs], ['callees', calleeQs], ['all', [...callerQs, ...calleeQs]]]) {
    summary[kind] = { strict: agg(qs, 'ratioStrict'), realistic: agg(qs, 'ratioRealistic'), targeted: agg(qs, 'ratioTargeted'), cgTokensMedian: agg(qs, 'cg').median };
  }
  // Fair sample: random Service/Repository methods with 2 to 30 direct callers (not hubs).
  const fair = pickFair(t, graph, 20, 7);
  const fairQs = [];
  for (const x of fair.picks) await callerQuestion(x, fairQs);
  const fairSummary = { poolSize: fair.poolSize, n: fairQs.filter((q) => !q.error).length, strict: agg(fairQs, 'ratioStrict'), realistic: agg(fairQs, 'ratioRealistic'), targeted: agg(fairQs, 'ratioTargeted'), cgTokensMedian: agg(fairQs, 'cg').median };
  const out = { fair: { summary: fairSummary, qs: fairQs }, repo: name, sourceFiles: files.size, cloneTokens: tok(repoChars), summary, callerQs, calleeQs };
  fs.writeFileSync(outFile(t, 'tokens.json'), JSON.stringify(out, null, 2));
  const f = (v) => (v >= 100 ? v.toFixed(0) : v.toFixed(1));
  for (const k of ['callers', 'callees', 'all']) {
    const s = summary[k];
    console.log(`  ${k.padEnd(8)} n=${s.strict.n} ratio strict median ${f(s.strict.median)} mean ${f(s.strict.mean)} | realistic median ${f(s.realistic.median)} mean ${f(s.realistic.mean)} | targeted median ${f(s.targeted.median)} mean ${f(s.targeted.mean)} | CG tokens median ${s.cgTokensMedian}`);
  }
  { const s = fairSummary; console.log(`  fair     n=${s.n} (pool ${s.poolSize}) ratio strict median ${f(s.strict.median)} mean ${f(s.strict.mean)} | realistic median ${f(s.realistic.median)} mean ${f(s.realistic.mean)} | targeted median ${f(s.targeted.median)} mean ${f(s.targeted.mean)} | CG tokens median ${s.cgTokensMedian}`); }
  const bad = [...callerQs, ...calleeQs].filter((q) => q.error);
  for (const q of bad) console.log(`  ERROR ${q.q}: ${q.error}`);
  const miss = calleeQs.filter((q) => q.filesNotInIndex > 0);
  for (const q of miss) console.log(`  NOTE ${q.q}: ${q.filesNotInIndex} callee files not found in clone`);
}
main().catch((e) => { console.error(e); process.exit(1); });
