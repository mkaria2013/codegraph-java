'use strict';
/** Graph statistics for one target. Run: node bench/graph-stats.js <target> [--out file.json] */
const fs = require('fs');
const { target, profile, readGraph, outFile, CG } = require('./lib');
const { buildChunks } = require(`${CG}/test/load/measure`);

const count = (items, key) => { const m = {}; for (const x of items) { const k = key(x); m[k] = (m[k] || 0) + 1; } return m; };

function stats(name) {
  const t = target(name);
  const MEMBER = profile(t).memberKinds;
  const g = readGraph(t);
  const size = fs.statSync(t.graph).size;
  const chunks = buildChunks(g, 'bench-upload-0001', 1024 * 1024);
  const chunkBytes = chunks.map((c) => Buffer.byteLength(JSON.stringify(c)));
  const ids = new Map(g.nodes.map((n) => [n.id, n]));
  const edgeEndsMissing = g.edges.filter((e) => !ids.has(e.from) || !ids.has(e.to)).length;
  const dupIds = g.nodes.length - ids.size;
  const entryLayer = (n) => n.layer === 'Controller' || n.layer === 'Api';
  return {
    repo: name, lang: t.lang, nodes: g.nodes.length, edges: g.edges.length, commits: g.commits.length,
    members: g.nodes.filter((n) => MEMBER.has(n.kind)).length,
    methods: g.nodes.filter((n) => n.kind === 'Method').length,
    jsonBytes: size, chunks1MiB: chunks.length, maxChunkBytes: Math.max(...chunkBytes),
    byLayer: count(g.nodes, (n) => n.layer),
    byKind: count(g.nodes, (n) => n.kind),
    byLayerMembers: count(g.nodes.filter((n) => MEMBER.has(n.kind)), (n) => n.layer),
    edgesByType: count(g.edges, (e) => e.type),
    tableNodes: g.nodes.filter((n) => n.layer === 'Table').length,
    procedureNodes: g.nodes.filter((n) => n.layer === 'Procedure').length,
    routes: g.nodes.filter((n) => n.route).length,
    controllerMethods: g.nodes.filter((n) => n.layer === 'Controller' && n.kind === 'Method').length,
    controllerMethodsWithRoute: g.nodes.filter((n) => n.layer === 'Controller' && n.kind === 'Method' && n.route).length,
    closedGenericNodes: g.nodes.filter((n) => n.role === 'closed-generic').length,
    apiMethods: g.nodes.filter((n) => n.layer === 'Api' && n.kind === 'Method').length,
    entryMethodsWithoutRoute: g.nodes.filter((n) => entryLayer(n) && n.kind === 'Method' && !n.route && n.role == null).length,
    commitsWithIssueKeys: g.commits.filter((c) => c.issueKeys && c.issueKeys.length).length,
    edgeEndsMissing, dupIds, meta: g.meta,
  };
}

if (require.main === module) {
  const name = process.argv[2];
  const s = stats(name);
  const i = process.argv.indexOf('--out');
  const file = i >= 0 ? process.argv[i + 1] : outFile(target(name), 'stats.json');
  fs.writeFileSync(file, JSON.stringify(s, null, 2));
  console.log(JSON.stringify(s, null, 2));
}
module.exports = { stats };
