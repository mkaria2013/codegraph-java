'use strict';
/**
 * Writes bench/RESULTS.md (to stdout) from the JSON files in out/. Run: node bench/make-report.js [target ...] > bench/RESULTS.md
 * One table per measurement. Every table names its source files. A missing file shows "n/a" (and is listed at the end), never a made-up number.
 */
const fs = require('fs');
const { OUT, ALL, median, mean } = require('./lib');
const names = process.argv.slice(2).filter((a) => !a.startsWith('--'));
const R = names.length ? names : ALL;
const miss = [];
const J = (f) => { try { return JSON.parse(fs.readFileSync(`${OUT}/${f}`, 'utf8')); } catch { miss.push(f); return null; } };
const T = (f) => { try { return fs.readFileSync(`${OUT}/${f}`, 'utf8'); } catch { return null; } };
const f1 = (x) => (x >= 100 ? x.toFixed(0) : x.toFixed(1));
const mb = (b) => (b / 1048576).toFixed(1);
const out = [];
const p = (s = '') => out.push(s);
const NA = 'n/a';
const row = (...c) => `| ${c.join(' | ')} |`;
const head = (...c) => { if (out.length && out[out.length - 1] !== '') p(); p(row(...c)); p(row(...c.map(() => '---'))); };
const pct = (a, b) => (b ? ((100 * a) / b).toFixed(1) + '%' : NA);

const survey = J('survey.json') || {};
const stats = Object.fromEntries(R.map((r) => [r, J(`${r}-stats.json`)]));

p('# codegraph-java benchmark results');
p();
p(`Generated ${new Date().toISOString()} by bench/make-report.js. Every number comes from a file in the out folder; the file is named under each table.`);
p();
const empty = R.filter((r) => stats[r] && (stats[r].methods === 0 || !stats[r].edgesByType.calls));
if (empty.length) { p('**WARNING: the graph of ' + empty.join(', ') + ' has no Method nodes or no calls edges. Every measurement below is empty or vacuous. Do not read it as a pass.**'); p(); }
p('## 1. Projects (source: survey.json)');
head('Project', 'Ref', 'Commit', '.java files', '.java lines', 'test files', '@RestController', '@Controller', '@Path', '@Service', '@Entity', 'Data repos', '@Query', 'JdbcTemplate', 'MyBatis', 'JPA imports', 'Hibernate imports');
for (const r of R) { const s = survey[r]; if (!s) { p(row(r, ...Array(16).fill(NA))); continue; } const c = s.counts; p(row(r, s.ref, s.sha.slice(0, 10), s.javaFiles, s.javaLines, s.testJavaFiles, c.restController, c.controller, c.jaxrsPath, c.service, c.entity, c.dataRepository, c.query, c.jdbcTemplate, c.mybatis, c.jpaImport, c.hibernateImport)); }

p(); p('## 2. Size and extraction (sources: <target>-stats.json, <target>-extract.time, <target>-extract.log)');
head('Project', 'Nodes', 'Edges', 'Commits', 'Members (Method nodes)', 'JSON MiB', '1 MiB chunks', 'Extract s', 'Tables', 'Procedures', 'Routes', 'Edge ends missing', 'Duplicate ids');
for (const r of R) {
  const s = stats[r]; const tm = T(`${r}-extract.time`); const sec = tm && /seconds=(\d+)/.exec(tm);
  if (!s) { p(row(r, ...Array(12).fill(NA))); continue; }
  p(row(r, s.nodes, s.edges, s.commits, s.members, mb(s.jsonBytes), s.chunks1MiB, sec ? sec[1] : NA, s.tableNodes, s.procedureNodes, s.routes, s.edgeEndsMissing, s.dupIds));
}
p(); p('Quality line of the extractor (source: <target>-extract.log):'); p();
for (const r of R) { const l = T(`${r}-extract.log`); const q = l && l.split('\n').filter((x) => /^Quality:/.test(x)).pop(); p(`- ${r}: ${q || NA}`); }

const table = (title, key, set) => {
  p(); p(`### ${title} (source: <target>-stats.json)`);
  const ks = [...new Set(R.flatMap((r) => (stats[r] ? Object.keys(stats[r][key]) : [])))];
  if (set) ks.sort((a, b) => (set.indexOf(a) + 99) % 99 - (set.indexOf(b) + 99) % 99);
  head(title.split(' ').pop(), ...R);
  for (const k of ks) p(row(k, ...R.map((r) => (stats[r] ? stats[r][key][k] || 0 : NA))));
};
p(); p('## 3. Graph content');
table('Nodes by layer', 'byLayer', ['Script', 'Route', 'View', 'Page', 'Controller', 'Api', 'Service', 'Manager', 'Repository', 'Procedure', 'Table', 'Model', 'Other', 'Test']);
table('Nodes by kind', 'byKind');
table('Edges by type', 'edgesByType');
table('Members (Method nodes) by layer', 'byLayerMembers');

p(); p('## 4. Token baseline (source: <target>-tokens.json)');
p('Ratio = tokens that a grep-based agent reads in the real clone (.java files) / answerTokens of the CodeGraph tool. Higher = more saving.');
p('Strict = every file that contains the name, read in full. Realistic = same files, first 400 lines. Targeted = only files with a call-shaped match.'); p();
head('Project', 'Question set', 'n', 'CodeGraph tokens (median)', 'Strict median', 'Strict mean', 'Realistic median', 'Realistic mean', 'Targeted median', 'Targeted mean');
const all = { callers: [], callees: [] };
const tokens = Object.fromEntries(R.map((r) => [r, J(`${r}-tokens.json`)]));
for (const r of R) {
  const t = tokens[r]; if (!t) { p(row(r, ...Array(9).fill(NA))); continue; }
  for (const k of ['callers', 'callees', 'all']) { const s = t.summary[k]; p(row(r, k === 'callers' ? 'who calls X (depth 3)' : k === 'callees' ? 'what does X call (depth 3)' : 'all', s.strict.n, s.cgTokensMedian, f1(s.strict.median), f1(s.strict.mean), f1(s.realistic.median), f1(s.realistic.mean), f1(s.targeted.median), f1(s.targeted.mean))); }
  all.callers.push(...t.callerQs.filter((q) => !q.error)); all.callees.push(...t.calleeQs.filter((q) => !q.error));
}
const agg = (qs, k) => (qs.length ? `${f1(median(qs.map((q) => q[k])))} / ${f1(mean(qs.map((q) => q[k])))}` : NA);
p(); p('Overall, all projects together (median / mean ratio):'); p();
head('Set', 'n', 'Strict', 'Realistic', 'Targeted');
p(row('who calls X', all.callers.length, agg(all.callers, 'ratioStrict'), agg(all.callers, 'ratioRealistic'), agg(all.callers, 'ratioTargeted')));
p(row('what does X call', all.callees.length, agg(all.callees, 'ratioStrict'), agg(all.callees, 'ratioRealistic'), agg(all.callees, 'ratioTargeted')));
const both = [...all.callers, ...all.callees];
p(row('all', both.length, agg(both, 'ratioStrict'), agg(both, 'ratioRealistic'), agg(both, 'ratioTargeted')));
p(); p('### Fair sample: 20 random Service and Repository methods with 2 to 30 direct callers (fixed seed 7, generic names skipped)'); p();
head('Project', 'Pool', 'n', 'CodeGraph tokens (median)', 'Strict median', 'Strict mean', 'Realistic median', 'Realistic mean', 'Targeted median', 'Targeted mean');
for (const r of R) { const t = tokens[r]; if (!t || !t.fair) { p(row(r, ...Array(9).fill(NA))); continue; } const s = t.fair.summary; p(row(r, s.poolSize, s.n, s.cgTokensMedian, f1(s.strict.median), f1(s.strict.mean), f1(s.realistic.median), f1(s.realistic.mean), f1(s.targeted.median), f1(s.targeted.mean))); }
p(); p('Every question:');
for (const r of R) {
  const t = tokens[r]; if (!t) continue;
  p(); p(`#### ${r} (${t.sourceFiles} .java files, ${t.cloneTokens} tokens in the clone)`); p();
  head('Question', 'Found', 'Files (strict)', 'CodeGraph', 'Strict', 'Realistic', 'Targeted', 'Ratio strict', 'Ratio realistic');
  for (const q of t.callerQs) p(q.error ? row(`who calls ${q.q}`, 'ERROR', q.error, '', '', '', '', '', '') : row(`who calls ${q.q}`, q.callersFound, q.filesStrict, q.cg, q.strict, q.realistic, q.targeted, f1(q.ratioStrict), f1(q.ratioRealistic)));
  for (const q of t.calleeQs) p(q.error ? row(`what does ${q.q} call`, 'ERROR', q.error, '', '', '', '', '', '') : row(`what does ${q.q} call`, q.calleesFound, q.filesStrict, q.cg, q.strict, q.realistic, q.targeted, f1(q.ratioStrict), f1(q.ratioRealistic)));
}

p(); p('## 5. Tool answer size and latency (source: <target>-tools.json; hash-indexed memory store, one process)');
p('Rule: no answer above 8000 tokens.'); p();
head('Project', 'Tool', 'Calls', 'ms median', 'ms max', 'answerTokens median', 'answerTokens max', 'Over 8000');
const tools = Object.fromEntries(R.map((r) => [r, J(`${r}-tools.json`)]));
for (const r of R) {
  const t = tools[r]; if (!t) { p(row(r, ...Array(7).fill(NA))); continue; }
  const by = {}; for (const x of t.rows) (by[x.tool] = by[x.tool] || []).push(x);
  for (const [tool, rs] of Object.entries(by)) { const ms = rs.map((x) => x.ms); const tk = rs.map((x) => x.answerTokens || 0); p(row(r, tool, rs.length, f1(median(ms)), f1(Math.max(...ms)), Math.round(median(tk)), Math.max(...tk), rs.filter((x) => x.answerTokens > 8000).length)); }
  if (t.issueNote) p(row(r, 'get_issue_impact', 0, '-', '-', '-', '-', t.issueNote));
}
p(); p('Flags (empty, error, thrown, over 8000):'); p();
let nflags = 0;
for (const r of R) { const t = tools[r]; if (!t) continue; for (const x of t.rows.filter((y) => y.flag)) { nflags++; p(`- ${r}: ${x.flag} ${x.tool} ${x.target}${x.answerTokens ? ' (' + x.answerTokens + ' tokens)' : ''}${x.error ? ' ' + x.error : ''}`); } }
if (!nflags) p('- none');
p(); p('Targets picked:'); p();
for (const r of R) { const t = tools[r]; if (!t) continue; p(`- ${r} hubs: ${t.targets.hubs.map((h) => `${h.cls.split('.').pop()}.${h.name} (${h.directCallers})`).join(', ')}`); p(`- ${r} endpoints: ${t.targets.endpoints.map((h) => `${h.cls.split('.').pop()}.${h.name} (${h.directCallees} callees)`).join(', ')}`); p(`- ${r} feature words: ${t.featureWords.join(', ')}`); }

p(); p('## 6. Completeness (source: <target>-completeness.json)');
p('Each query: the tool answer, all pages, must equal a plain reference walk of the graph (members, depth, layer counts, tests, hubs, page order, repeat read).'); p();
head('Project', 'Targets', 'Queries', 'Equal to reference', 'Members checked', 'Multi-page', 'With hubs');
for (const r of R) { const c = J(`${r}-completeness.json`); if (!c) { p(row(r, ...Array(6).fill(NA))); continue; } const s = c.summary; p(row(r, s.targets, s.queries, `${s.ok} (${pct(s.ok, s.queries)})`, s.membersChecked, s.multiPage, s.withHubs)); }
for (const r of R) { const c = J(`${r}-completeness.json`); if (!c) continue; for (const x of c.rows.filter((y) => !y.ok)) p(`- FAIL ${r}: ${x.target} ${x.direction} tests=${x.includeTests}: ${x.problems.slice(0, 3).join('; ')}`); }

p(); p('## 7. Precision against the source text (source: <target>-precision.json)');
p('Random sample, fixed seed. The extractor is not trusted: the check reads the source files. calls 300, routes 300, reads/writes 200, nodes 1000.'); p();
head('Project', 'Check', 'Available', 'Checked', 'Pass', 'Fail', 'Pass rate', 'Pass classes');
const prec = Object.fromEntries(R.map((r) => [r, J(`${r}-precision.json`)]));
const PK = [['calls', 'calls: callee name in caller text'], ['routes', 'routes: static segments in controller file'], ['readsWrites', 'reads/writes: entity, SQL, JPQL path or repository call'], ['nodes', 'nodes: file exists, name on line'], ['nodesClosedGeneric', 'closed generic nodes: interface declaration on the line'], ['nodesJoinTable', 'join table nodes: @JoinTable in file, entity declaration line'], ['nodesUndeclaredTable', 'tables without file: declared by @Table or CREATE TABLE']];
for (const r of R) {
  const x = prec[r]; if (!x) { p(row(r, ...Array(7).fill(NA))); continue; }
  for (const [k, label] of PK) {
    const c = x[k]; if (!c) continue;
    const cls = k === 'readsWrites' ? `strong ${c.strong}, pathJoin ${c.pathJoin}, weak ${c.weak}` : k === 'routes' ? `direct ${c.pass - c.viaConstant}, viaConstant ${c.viaConstant}` : '';
    p(row(r, label, x.totals.available[k], c.checked, c.pass, c.fail, pct(c.pass, c.checked), cls));
  }
}
p(); p('Failures (max 20 per check and project). A failure is real until the source shows that the checker is limited:');
for (const r of R) { const x = prec[r]; if (!x) continue; for (const [k] of PK) if (x[k]) for (const f of x[k].failures) p(`- ${r} ${k}: ${f.file || ''}:${f.line || ''} ${f.why}${f.id ? ' [' + f.id + ']' : ''}${f.from ? ' [' + f.from + ' -> ' + f.to + ']' : ''}`); }

const v1 = (f) => { try { return JSON.parse(fs.readFileSync(`${OUT}/v1/${f}`, 'utf8')); } catch { return null; } };
p(); p('## 8. Version comparison (out/v1 against this run)'); p();
head('Project', 'Number', 'v1', 'now');
for (const r of R) {
  const a = v1(`${r}-stats.json`), b = stats[r]; if (!a || !b) continue;
  const get = (s, k) => (k.startsWith('e:') ? s.edgesByType[k.slice(2)] || 0 : s[k] || 0);
  for (const [label, k] of [['nodes', 'nodes'], ['edges', 'edges'], ['Method nodes', 'methods'], ['routes', 'routes'], ['tables', 'tableNodes'], ['procedures', 'procedureNodes'], ['closed generic nodes', 'closedGenericNodes'], ['reads edges', 'e:reads'], ['writes edges', 'e:writes'], ['executes edges', 'e:executes'], ['references edges', 'e:references'], ['joins edges', 'e:joins']]) { const x = get(a, k), y = get(b, k); if (x !== y) p(row(r, label, x, y)); }
  const ta = v1(`${r}-tools.json`), tb = tools[r];
  if (ta && tb) { const mx = (t) => Math.max(...t.rows.map((x) => x.answerTokens || 0)); if (mx(ta) !== mx(tb)) p(row(r, 'largest tool answer (tokens)', mx(ta), mx(tb))); }
}
p(); p('## 9. Step status and missing files');
const st = T('run-all.status');
p(); p(st ? '```\n' + st.trim() + '\n```' : 'No run-all.status file.');
if (miss.length) { p(); p('Missing files: ' + [...new Set(miss)].join(', ')); }
console.log(out.join('\n'));
