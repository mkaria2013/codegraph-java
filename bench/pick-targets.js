'use strict';
/** Pick benchmark targets from a graph, automatically. Same rules as the .NET picker; the language rules come from the profile. */
const { profile } = require('./lib');

/**
 * hubs: the methods with most direct callers (calls edges, plus callers through interfaces). Excludes Test layer and generic names.
 * endpoints: Controller/Api/Page methods (not Test) with the most direct callees (>= 3).
 */
function pickTargets(t, graph, nHubs = 10, nEndpoints = 10) {
  const P = profile(t);
  const nodes = new Map(graph.nodes.map((n) => [n.id, n]));
  const callerCount = new Map(), calleeCount = new Map();
  const callers = new Map(), callees = new Map();
  for (const e of graph.edges) {
    if (e.type !== 'calls') continue;
    if (!nodes.has(e.from) || !nodes.has(e.to)) continue;
    (callers.get(e.to) || callers.set(e.to, new Set()).get(e.to)).add(e.from);
    (callees.get(e.from) || callees.set(e.from, new Set()).get(e.from)).add(e.to);
  }
  for (const [k, v] of callers) callerCount.set(k, v.size);
  for (const [k, v] of callees) calleeCount.set(k, v.size);
  const methods = graph.nodes.filter((n) => n.kind === 'Method' && P.isCode(n));
  const hubs = methods
    .filter((n) => !P.generic.has(n.name) && n.name.length >= 4 && P.hubOk(n) && (callerCount.get(n.id) || 0) >= 2)
    .sort((a, b) => (callerCount.get(b.id) || 0) - (callerCount.get(a.id) || 0))
    .slice(0, nHubs)
    .map((n) => ({ id: n.id, name: n.name, cls: n.cls, layer: n.layer, file: n.file, directCallers: callerCount.get(n.id) }));
  const endpoints = methods
    .filter((n) => (n.route || (P.endpointLayers.includes(n.layer) && P.endpointFile.test(n.file))) && (calleeCount.get(n.id) || 0) >= 3)
    .sort((a, b) => (calleeCount.get(b.id) || 0) - (calleeCount.get(a.id) || 0))
    .slice(0, nEndpoints)
    .map((n) => ({ id: n.id, name: n.name, cls: n.cls, layer: n.layer, file: n.file, directCallees: calleeCount.get(n.id) }));
  // Plain fallback if a repo has no controller-like layer with callees: take the largest-callee non-test methods.
  if (endpoints.length < nEndpoints) {
    const have = new Set(endpoints.map((e) => e.id));
    const extra = methods.filter((n) => !have.has(n.id) && (calleeCount.get(n.id) || 0) >= 3)
      .sort((a, b) => (calleeCount.get(b.id) || 0) - (calleeCount.get(a.id) || 0)).slice(0, nEndpoints - endpoints.length)
      .map((n) => ({ id: n.id, name: n.name, cls: n.cls, layer: n.layer, file: n.file, directCallees: calleeCount.get(n.id), fallback: true }));
    endpoints.push(...extra);
  }
  return { hubs, endpoints };
}
/**
 * Fair sample for the pitch: n methods picked at random (fixed seed) among Service and Repository methods
 * that have 2 to 30 direct callers (calls edges). Generic names are skipped (same rule as for hubs), so grep is not made worse than it is.
 */
function pickFair(t, graph, n = 20, seed = 7) {
  const P = profile(t);
  const nodes = new Map(graph.nodes.map((x) => [x.id, x]));
  const callers = new Map();
  for (const e of graph.edges) {
    if (e.type !== 'calls' || !nodes.has(e.from) || !nodes.has(e.to)) continue;
    (callers.get(e.to) || callers.set(e.to, new Set()).get(e.to)).add(e.from);
  }
  const pool = graph.nodes.filter((x) => x.kind === 'Method' && ['Service', 'Repository'].includes(x.layer) && P.isCode(x)
    && !P.generic.has(x.name) && x.name.length >= 4 && P.hubOk(x) && (callers.get(x.id) || new Set()).size >= 2 && callers.get(x.id).size <= 30)
    .sort((a, b) => (a.id < b.id ? -1 : 1));
  let a = seed >>> 0; // mulberry32
  const rand = () => { a = (a + 0x6D2B79F5) >>> 0; let z = a; z = Math.imul(z ^ (z >>> 15), z | 1); z ^= z + Math.imul(z ^ (z >>> 7), z | 61); return ((z ^ (z >>> 14)) >>> 0) / 4294967296; };
  for (let i = 0; i < Math.min(n, pool.length); i++) { const j = i + Math.floor(rand() * (pool.length - i)); [pool[i], pool[j]] = [pool[j], pool[i]]; }
  return { poolSize: pool.length, picks: pool.slice(0, n).map((x) => ({ id: x.id, name: x.name, cls: x.cls, layer: x.layer, file: x.file, directCallers: callers.get(x.id).size })) };
}
module.exports = { pickTargets, pickFair };
