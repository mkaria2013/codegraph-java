'use strict';
/**
 * Precision check. Run: node bench/precision.js <graph.json> <projectRoot> [--out file.json] [--seed N]
 * It checks facts of the graph against the source text. It does not trust the extractor and does not run the project.
 *   calls    : 300 random edges. The caller lines [line, lineEnd] must contain the callee name (or "new <Class>", super(, this( for a constructor).
 *   routes   : every route node, max 300. Every static segment of the route text must be in the controller file.
 *   reads/writes : 200 random edges. The caller text (with the annotations above it) must have the entity name, or SQL text with
 *                  the table name (strong), or a repository/DAO/template call or a repository class name (weak).
 *   nodes    : 1000 random nodes. The file must exist, the line must exist, and the declaration name must be on that line.
 * Output: pass/fail counts and the first 20 failures of each kind with file and line. Exit code 1 when a check fails.
 * The sample is random but fixed by --seed (default 1), so a run can be repeated.
 */
const fs = require('fs');
const path = require('path');

const LIMITS = { calls: 300, routes: 300, rw: 200, nodes: 1000, failuresShown: 20 };

function rng(seed) { // mulberry32
  let a = seed >>> 0;
  return () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}
function sample(arr, n, rand) {
  if (arr.length <= n) return arr.slice();
  const a = arr.slice();
  for (let i = 0; i < n; i++) { const j = i + Math.floor(rand() * (a.length - i)); [a[i], a[j]] = [a[j], a[i]]; }
  return a.slice(0, n);
}

/** Remove comments. Keeps line breaks, so that line numbers stay right. Does not touch string text. */
function stripComments(text) {
  let out = '', i = 0, inStr = null;
  while (i < text.length) {
    const c = text[i], d = text[i + 1];
    if (inStr) {
      out += c;
      if (c === '\\' && inStr !== '"""') { out += d || ''; i += 2; continue; }
      if (inStr === '"""' ? text.startsWith('"""', i) : c === inStr) { if (inStr === '"""') { out += '""'; i += 3; } else i++; inStr = null; continue; }
      i++; continue;
    }
    if (c === '/' && d === '/') { while (i < text.length && text[i] !== '\n') i++; continue; }
    if (c === '/' && d === '*') { i += 2; while (i < text.length && !(text[i] === '*' && text[i + 1] === '/')) { if (text[i] === '\n') out += '\n'; i++; } i += 2; continue; }
    if (c === '"' && text.startsWith('"""', i)) { inStr = '"""'; out += '"""'; i += 3; continue; }
    if (c === '"' || c === "'") { inStr = c; out += c; i++; continue; }
    out += c; i++;
  }
  return out;
}

function makeReader(root) {
  const cache = new Map();
  const abs = path.resolve(root);
  const get = (rel) => {
    if (cache.has(rel)) return cache.get(rel);
    let r = null;
    if (rel && !rel.split('/').includes('..')) {
      const full = path.resolve(abs, rel);
      if (full.startsWith(abs)) {
        try { const raw = fs.readFileSync(full, 'utf8').replace(/\r\n?/g, '\n'); r = { raw, lines: raw.split('\n'), clean: null }; } catch { r = null; }
      }
    }
    cache.set(rel, r);
    return r;
  };
  const clean = (rel) => { const f = get(rel); if (!f) return null; if (f.clean === null) { f.clean = stripComments(f.raw); f.cleanLines = f.clean.split('\n'); } return f; };
  return { get, clean };
}

/**
 * Project index, built on first use: class name -> files, constants (String NAME = expr;), @Entity(name=...) names.
 * It reads only .java text of the project. It never uses the graph.
 */
function makeProject(root, reader) {
  const abs = path.resolve(root);
  let idx = null;
  const SKIP = new Set(['.git', 'node_modules', 'target', 'build', '.gradle', '.idea', 'out']);
  const walkDir = (dir, acc) => {
    let ents; try { ents = fs.readdirSync(dir, { withFileTypes: true }); } catch { return acc; }
    for (const e of ents) {
      if (e.isDirectory()) { if (!SKIP.has(e.name)) walkDir(path.join(dir, e.name), acc); }
      else if (e.name.endsWith('.java')) acc.push(path.relative(abs, path.join(dir, e.name)).split(path.sep).join('/'));
    }
    return acc;
  };
  const build = () => {
    if (idx) return idx;
    idx = { byClass: new Map(), consts: new Map(), entityNames: new Map() };
    const add = (m, k, v) => { const a = m.get(k); if (a) a.push(v); else m.set(k, [v]); };
    const constRe = /\bString\s+([A-Z][A-Z0-9_]*)\s*=\s*((?:"(?:[^"\\\n]|\\.)*"|[^;"])+);/g;
    const entRe = /@Entity\s*\(\s*name\s*=\s*"([^"]+)"\s*\)/g;
    for (const rel of walkDir(abs, [])) {
      add(idx.byClass, path.posix.basename(rel, '.java'), rel);
      const f = reader.clean(rel); if (!f) continue;
      let m; constRe.lastIndex = 0;
      while ((m = constRe.exec(f.clean))) add(idx.consts, m[1], { file: rel, expr: m[2] });
      entRe.lastIndex = 0;
      while ((m = entRe.exec(f.clean))) add(idx.entityNames, m[1], rel);
    }
    return idx;
  };
  let tabs = null;
  const tables = () => {
    if (tabs) return tabs;
    tabs = new Set(); const ix = build();
    const annRe = [/@Table\b/, /@JoinTable\b/, /@CollectionTable\b/, /@SecondaryTable\b/];
    for (const files of ix.byClass.values()) for (const rel of files) {
      const f = reader.clean(rel); if (!f || !/@(Table|JoinTable|CollectionTable|SecondaryTable|Entity)\b/.test(f.clean)) continue;
      for (const re of annRe) for (const a of annotationArgs(f.clean, re)) { const nm = splitArgs(a).find((x) => x.name === 'name'); if (nm) tabs.add(norm(evalExpr({ build }, nm.expr, rel))); }
      for (const a of annotationArgs(f.clean, /@Entity\b/)) { const nm = splitArgs(a).find((x) => x.name === 'name'); if (nm) tabs.add(norm(evalExpr({ build }, nm.expr, rel))); }
      if (/@Entity\b/.test(f.clean) && !/@Table\b/.test(f.clean)) tabs.add(norm(path.posix.basename(rel, '.java')));
    }
    const sqlFiles = []; const walkSql = (d) => { let es; try { es = fs.readdirSync(d, { withFileTypes: true }); } catch { return; } for (const e of es) { if (e.isDirectory()) { if (!SKIP.has(e.name)) walkSql(path.join(d, e.name)); } else if (/\.sql$/i.test(e.name)) sqlFiles.push(path.join(d, e.name)); } };
    walkSql(abs);
    for (const sf of sqlFiles) { let t; try { t = fs.readFileSync(sf, 'utf8'); } catch { continue; } for (const m of t.matchAll(/create\s+table\s+(?:if\s+not\s+exists\s+)?[`"\[]?([\w.]+)/gi)) tabs.add(norm(m[1].split('.').pop())); }
    return tabs;
  };
  return { build, tables };
}

const simple = (cls) => (cls || '').split('.').pop();
const esc = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const word = (name) => new RegExp('(?<![A-Za-z0-9_$])' + esc(name) + '(?![A-Za-z0-9_$])');

/** Text of lines [line, lineEnd] of a file, comments removed. Returns null if the file is not readable. */
function range(reader, n, withAnnotations) {
  const f = reader.clean(n.file);
  if (!f || !n.line) return null;
  let from = n.line - 1;
  const to = Math.min(f.cleanLines.length, n.lineEnd || n.line);
  if (withAnnotations) { // go up over annotation lines (also multi-line annotations) above the declaration
    let k = from - 1, steps = 0;
    while (k >= 0 && steps < 20) {
      const raw = (f.lines[k] || '').trim();
      const isComment = /^(\/\/|\/\*|\*)/.test(raw);
      if (!isComment && (raw === '' || /[;{}]\s*$/.test(raw))) break;
      from = k; k--; steps++;
    }
  }
  return f.cleanLines.slice(from, to).join('\n');
}

/** Split an expression at top-level "+" (not inside strings or parentheses). */
function splitPlus(expr) {
  const parts = []; let cur = '', depth = 0, str = null;
  for (let i = 0; i < expr.length; i++) {
    const c = expr[i];
    if (str) { cur += c; if (c === '\\') { cur += expr[++i] || ''; } else if (c === str) str = null; continue; }
    if (c === '"') { str = c; cur += c; continue; }
    if (c === '(') depth++; else if (c === ')') depth--;
    if (c === '+' && depth === 0) { parts.push(cur); cur = ''; continue; }
    cur += c;
  }
  parts.push(cur);
  return parts.map((x) => x.trim()).filter(Boolean);
}
const unescape = (s) => s.replace(/\\(.)/g, (m, c) => ({ n: '\n', t: '\t' }[c] || c));

/** Value of a String constant reference (NAME or Cls.NAME), looked up in the project. Returns null if unknown. */
function resolveConst(proj, ref, fromFile, depth) {
  if (depth > 5) return null;
  const segs = ref.split('.'); const name = segs.pop(); const qual = segs.pop();
  const cands = proj.build().consts.get(name);
  if (!cands) return null;
  let c = (qual && cands.find((x) => path.posix.basename(x.file, '.java') === qual)) || cands.find((x) => x.file === fromFile) || (cands.length === 1 ? cands[0] : null);
  if (!c) return null;
  return evalExpr(proj, c.expr, c.file, depth + 1);
}
/** Value of a string expression: literals, constants, "+" joins. Unknown parts give ''. */
function evalExpr(proj, expr, fromFile, depth = 0) {
  let out = '';
  for (let p of splitPlus(expr)) {
    while (p.startsWith('(') && p.endsWith(')')) p = p.slice(1, -1).trim();
    if (/^"""[\s\S]*"""$/.test(p)) out += p.slice(3, -3);
    else if (/^"(?:[^"\\]|\\.)*"$/.test(p)) out += unescape(p.slice(1, -1));
    else if (/^[A-Za-z_][\w.]*$/.test(p)) out += resolveConst(proj, p, fromFile, depth) || '';
  }
  return out;
}
/** Argument text of the first annotation call that starts with the given regex (balanced parentheses, strings respected). */
function annotationArgs(text, startRe) {
  const res = []; const re = new RegExp(startRe.source + '\\s*\\(', 'g'); let m;
  while ((m = re.exec(text))) {
    let i = re.lastIndex, depth = 1, str = null; const start = i;
    for (; i < text.length && depth > 0; i++) {
      const c = text[i];
      if (str) { if (c === '\\') i++; else if (c === str) str = null; continue; }
      if (c === '"') str = c; else if (c === '(') depth++; else if (c === ')') depth--;
    }
    res.push(text.slice(start, i - 1));
  }
  return res;
}
/** Top-level arguments of an annotation as {name, expr}; a bare first argument has name "value". */
function splitArgs(args) {
  const out = []; let cur = '', depth = 0, str = null;
  const push = () => { const t = cur.trim(); cur = ''; if (!t) return; const m = /^([A-Za-z_]\w*)\s*=\s*([\s\S]*)$/.exec(t); out.push(m && !/^=/.test(m[2]) ? { name: m[1], expr: m[2] } : { name: 'value', expr: t }); };
  for (let i = 0; i < args.length; i++) {
    const c = args[i];
    if (str) { cur += c; if (c === '\\') cur += args[++i] || ''; else if (c === str) str = null; continue; }
    if (c === '"') str = c; else if (c === '(' || c === '{') depth++; else if (c === ')' || c === '}') depth--;
    if (c === ',' && depth === 0) { push(); continue; }
    cur += c;
  }
  push();
  return out;
}

/** Entity file for a JPQL or type name: class name first, then @Entity(name = ...). Needs an @Entity annotation in the file. */
function entityFile(proj, reader, name) {
  const idx = proj.build();
  const simpleName = name.split('.').pop();
  const files = (idx.byClass.get(simpleName) || []).filter((f) => /@Entity\b/.test(reader.clean(f).clean));
  if (files.length) return files[0];
  const byName = idx.entityNames.get(simpleName);
  return byName ? byName[0] : null;
}
/** Table name of an entity file, from @Table(name), else @Entity(name), else the class name. Constants are resolved. */
function tableOfFile(proj, reader, file) {
  const f = reader.clean(file);
  for (const a of annotationArgs(f.clean, /@Table\b/)) {
    const n = splitArgs(a).find((x) => x.name === 'name');
    if (n) { const v = evalExpr(proj, n.expr, file); if (v) return v; }
  }
  for (const a of annotationArgs(f.clean, /@Entity\b/)) {
    const n = splitArgs(a).find((x) => x.name === 'name');
    if (n) { const v = evalExpr(proj, n.expr, file); if (v) return v; }
  }
  return path.posix.basename(file, '.java');
}
/** Declared element type of a field of an entity file (Set<X> gives X). Looks in superclasses too. */
function fieldType(proj, reader, file, field, depth = 0) {
  if (depth > 3) return null;
  const f = reader.clean(file);
  const re = new RegExp('(?:^|[;{}\\s])((?:[\\w.]+)(?:\\s*<[^;=()]*>)?)\\s+' + esc(field) + '\\s*(?:;|=)');
  const m = re.exec(f.clean.replace(/@\w+(?:\([^)]*\))?/g, ' '));
  if (m) {
    let t = m[1];
    if (t.includes('<')) { const inner = t.slice(t.indexOf('<') + 1, t.lastIndexOf('>')); t = inner.split(',').pop().replace(/\?\s*(extends|super)\s+/, '').trim(); }
    return t.replace(/<.*$/, '').split('.').pop();
  }
  const sup = /\bclass\s+\w+(?:<[^{]*?>)?\s+extends\s+([\w.]+)/.exec(f.clean);
  if (sup) { const sf = entityFile(proj, reader, sup[1]) || (proj.build().byClass.get(sup[1].split('.').pop()) || [])[0]; if (sf) return fieldType(proj, reader, sf, field, depth + 1); }
  return null;
}
const KW_ALIAS = new Set(['where', 'join', 'left', 'right', 'inner', 'outer', 'order', 'group', 'on', 'with', 'having', 'fetch', 'and', 'or', 'set', 'as']);
/**
 * Entities that a JPQL text reaches. roots = entities in from clauses; viaPath = entities reached by "join alias.field alias2".
 * Each entity is derived from the project source, not from the graph.
 */
function jpqlEntities(proj, reader, query) {
  const aliases = new Map(); const roots = new Set(); const viaPath = new Set();
  const re = /(?:\bfrom|\bjoin|,)\s+(?:fetch\s+)?([A-Za-z_][\w.]*)\s+(?:as\s+)?([A-Za-z_]\w*)/gi; let m;
  while ((m = re.exec(query))) {
    const target = m[1], alias = m[2];
    const noAlias = KW_ALIAS.has(alias.toLowerCase());
    const segs = target.split('.');
    if (segs.length > 1 && aliases.has(segs[0])) {
      let ent = aliases.get(segs[0]);
      for (const seg of segs.slice(1)) {
        const ef = ent && entityFile(proj, reader, ent); if (!ef) { ent = null; break; }
        ent = fieldType(proj, reader, ef, seg);
      }
      if (ent) { if (!noAlias) aliases.set(alias, ent); viaPath.add(ent); }
    } else if (segs.length === 1 || /^[a-z]/.test(segs[0]) === false) {
      const name = segs[segs.length - 1];
      if (entityFile(proj, reader, name)) { if (!noAlias) aliases.set(alias, name); roots.add(name); }
    }
  }
  return { roots, viaPath };
}
/** Query-like texts in a declaration text: @Query arguments (constants resolved), merged string literals, referenced constants. */
function queryTexts(proj, text, file) {
  const out = [];
  for (const a of annotationArgs(text, /@Query\b/)) {
    for (const x of splitArgs(a)) if (x.name === 'value' || x.name === 'query') out.push(evalExpr(proj, x.expr, file));
  }
  const merged = text.replace(/"\s*\+\s*"/g, '');
  for (const lit of merged.match(/"""[\s\S]*?"""|"(?:[^"\\\n]|\\.)*"/g) || []) out.push(lit.replace(/^"""|"""$|^"|"$/g, ''));
  const noStr = merged.replace(/"(?:[^"\\\n]|\\.)*"/g, '""');
  for (const m of noStr.matchAll(/\b((?:[A-Za-z_]\w*\.)*[A-Z][A-Z0-9_]{2,})\b/g)) { const v = resolveConst(proj, m[1], file, 0); if (v) out.push(v); }
  return out.filter((q) => /\b(select|from|update|delete)\b/i.test(q));
}

function checkCall(reader, e, from, to) {
  const text = range(reader, from, false);
  if (text === null) return { ok: false, why: `caller file or line not readable (${from.file}:${from.line})` };
  if (to.name === '.ctor') {
    const cls = simple(to.cls);
    const re = new RegExp('\\bnew\\s+(?:[\\w$]+\\.)*' + esc(cls) + '\\b|\\b(?:super|this)\\s*\\(|\\b' + esc(cls) + '::new\\b');
    return re.test(text) ? { ok: true } : { ok: false, why: `no "new ${cls}" in caller text` };
  }
  return word(to.name).test(text) ? { ok: true } : { ok: false, why: `callee name "${to.name}" not in caller text` };
}

function staticParts(route) {
  return route.split('/').flatMap((seg) => seg.split(/\{[^}]*\}/)).map((s) => s.trim()).filter((s) => s.length > 0);
}
function checkRoute(reader, proj, n) {
  const f = reader.clean(n.file);
  if (!f) return { ok: false, why: `controller file not readable (${n.file})` };
  const parts = staticParts(n.route);
  const missing = parts.filter((p) => !f.clean.includes(p));
  if (missing.length === 0) return { ok: true };
  // Constants in the mapping annotations (for example @RequestMapping(TbUrlConstants.RPC_V2_URL_PREFIX)): resolve them in the project.
  let pool = f.clean;
  for (const a of annotationArgs(f.clean, /@(?:\w*Mapping|Path)\b/)) {
    for (const x of splitArgs(a)) if (['value', 'path'].includes(x.name)) pool += '\n' + evalExpr(proj, x.expr.replace(/^\{|\}$/g, ''), n.file);
  }
  const still = parts.filter((p) => !pool.includes(p));
  return still.length === 0 ? { ok: true, strength: 'viaConstant' } : { ok: false, why: `route segment(s) not in file or its mapping constants: ${still.join(', ')} (route ${n.route})` };
}

const SQL_KW = /\b(select|insert|update|delete|from|join|into|call|merge|truncate)\b/i;
const REPO_CALL = /\b\w*(?:repository|repo|dao|mapper|template|entityManager|em|session|query)\w*\s*\.\s*\w+\s*\(/i;
const norm = (s) => s.toLowerCase().replace(/[_`"\[\]]/g, '');
function checkRW(reader, proj, e, from, to) {
  const text = range(reader, from, true);
  if (text === null) return { ok: false, why: `caller file or line not readable (${from.file}:${from.line})` };
  const entity = to.cls || '';
  if (entity && word(entity).test(text)) return { ok: true, strength: 'strong' };
  const tname = norm(to.name);
  const strings = text.match(/"""[\s\S]*?"""|"(?:[^"\\\n]|\\.)*"/g) || [];
  for (const s of strings) if (SQL_KW.test(s) && tname && norm(s).includes(tname)) return { ok: true, strength: 'strong' };
  // JPQL: derive the tables of the query root and of the joined path fields from the source.
  let viaPath = false;
  for (const q of queryTexts(proj, text, from.file)) {
    if (norm(q).includes(tname) && SQL_KW.test(q)) return { ok: true, strength: 'strong' };
    const { roots, viaPath: vp } = jpqlEntities(proj, reader, q);
    for (const r of roots) { const ef = entityFile(proj, reader, r); if (ef && norm(tableOfFile(proj, reader, ef)) === tname) return { ok: true, strength: 'strong' }; }
    for (const r of vp) { const ef = entityFile(proj, reader, r); if (ef && norm(tableOfFile(proj, reader, ef)) === tname) viaPath = true; }
  }
  if (viaPath) return { ok: true, strength: 'pathJoin' };
  if (entity && simple(from.cls).includes(entity) && /(Repository|Dao|DAO|Mapper|Repo)$/.test(simple(from.cls))) return { ok: true, strength: 'weak' };
  if (REPO_CALL.test(text)) return { ok: true, strength: 'weak' };
  return { ok: false, why: `no entity "${entity}", SQL or JPQL path to "${to.name}", or repository call in caller text` };
}

function declName(n) {
  if (n.kind === 'Method' && n.name === '.ctor') return simple(n.cls);
  if (n.kind === 'Table') return n.cls || n.name;
  return n.name;
}
const isClosed = (n) => n.role === 'closed-generic';
const isJoinTable = (n) => n.kind === 'Table' && !!n.file && (!n.cls || /join table/i.test(n.summary || ''));
const isPlainTable = (n) => n.kind === 'Table' && !n.file;
const TYPE_DECL = /\b(class|interface|enum|record|@interface)\s+\w+/;
/** A Table node without a file (found only in SQL or JPQL text): the project must declare that table (@Table, @JoinTable, @CollectionTable, @Entity name, or CREATE TABLE in a .sql file). */
function checkPlainTable(proj, reader, n) {
  const want = norm(n.name);
  const t = proj.tables();
  return t.has(want) ? { ok: true } : { ok: false, why: `table "${n.name}" is not declared by any entity annotation or CREATE TABLE in the project` };
}
function checkNode(reader, n) {
  if (!n.file) return { ok: false, why: 'node has no file' };
  const f = reader.get(n.file);
  if (!f) return { ok: false, why: `file does not exist: ${n.file}` };
  if (!n.line || n.line < 1 || n.line > f.lines.length) return { ok: false, why: `line ${n.line} is outside the file (${f.lines.length} lines)` };
  const name = declName(n);
  const line = f.lines[n.line - 1];
  // A declaration can span lines (return type on line 1, name on line 2). Allow the name before the first "(" within 6 lines.
  if (n.kind === 'Method' && !word(name).test(line)) {
    const span = f.lines.slice(n.line - 1, Math.min(n.lineEnd || n.line, n.line + 5)).join('\n');
    if (new RegExp('(?<![A-Za-z0-9_$])' + esc(name) + '\\s*\\(').test(span.split('{')[0])) return { ok: true };
  }
  return word(name).test(line) ? { ok: true } : { ok: false, why: `name "${name}" not on line ${n.line}: ${line.trim().slice(0, 100)}` };
}
/** A closed generic node sits on the line of the repository interface declaration of its owner type. */
function checkClosed(reader, n) {
  const f = reader.get(n.file);
  if (!f) return { ok: false, why: `file does not exist: ${n.file}` };
  const line = f.lines[(n.line || 0) - 1];
  if (line === undefined) return { ok: false, why: `line ${n.line} is outside the file` };
  const owner = simple(n.cls);
  return new RegExp('\\b(?:interface|class)\\s+' + esc(owner) + '\\b').test(line) ? { ok: true } : { ok: false, why: `declaration of "${owner}" not on line ${n.line}: ${line.trim().slice(0, 100)}` };
}
/** A join table node: the file has @JoinTable (or @CollectionTable) with this name, and the line is a type declaration (the entity). */
function checkJoinTable(reader, proj, n) {
  const f = reader.clean(n.file);
  if (!f) return { ok: false, why: `file does not exist: ${n.file}` };
  const line = f.cleanLines[(n.line || 0) - 1];
  if (line === undefined) return { ok: false, why: `line ${n.line} is outside the file` };
  const want = norm(n.name);
  let found = false;
  for (const a of [...annotationArgs(f.clean, /@JoinTable\b/), ...annotationArgs(f.clean, /@CollectionTable\b/)]) {
    const nm = splitArgs(a).find((x) => x.name === 'name');
    if (nm && norm(evalExpr(proj, nm.expr, n.file)) === want) found = true;
  }
  if (!found) return { ok: false, why: `no @JoinTable named "${n.name}" in ${n.file}` };
  return TYPE_DECL.test(line) ? { ok: true } : { ok: false, why: `line ${n.line} is not a type declaration: ${line.trim().slice(0, 100)}` };
}

function precision(graph, root, opts = {}) {
  const rand = rng(opts.seed || 1);
  const reader = makeReader(root);
  const proj = makeProject(root, reader);
  const byId = new Map(graph.nodes.map((n) => [n.id, n]));
  const result = {};
  const run = (kind, items, fn) => {
    const r = { checked: items.length, pass: 0, fail: 0, strong: 0, weak: 0, pathJoin: 0, viaConstant: 0, failures: [] };
    for (const it of items) {
      const res = fn(it);
      if (res.ok) { r.pass++; if (res.strength) r[res.strength]++; }
      else { r.fail++; if (r.failures.length < LIMITS.failuresShown) r.failures.push({ ...it.report, why: res.why }); }
    }
    if (kind !== 'readsWrites') { delete r.strong; delete r.weak; delete r.pathJoin; }
    if (kind !== 'routes') delete r.viaConstant;
    result[kind] = r;
  };

  const calls = graph.edges.filter((e) => e.type === 'calls' && byId.has(e.from) && byId.has(e.to));
  run('calls', sample(calls, LIMITS.calls, rand).map((e) => ({ e, report: { from: e.from, to: e.to, file: byId.get(e.from).file, line: byId.get(e.from).line } })),
    (it) => checkCall(reader, it.e, byId.get(it.e.from), byId.get(it.e.to)));

  const routes = graph.nodes.filter((n) => n.route);
  run('routes', sample(routes, LIMITS.routes, rand).map((n) => ({ n, report: { id: n.id, route: n.route, file: n.file, line: n.line } })),
    (it) => checkRoute(reader, proj, it.n));

  const rw = graph.edges.filter((e) => (e.type === 'reads' || e.type === 'writes') && byId.has(e.from) && byId.has(e.to));
  run('readsWrites', sample(rw, LIMITS.rw, rand).map((e) => ({ e, report: { type: e.type, from: e.from, to: e.to, file: byId.get(e.from).file, line: byId.get(e.from).line } })),
    (it) => checkRW(reader, proj, it.e, byId.get(it.e.from), byId.get(it.e.to)));

  const special = (n) => isClosed(n) || isJoinTable(n);
  const nodes = graph.nodes.filter((n) => n.kind !== 'Project' && n.kind !== 'Procedure' && !special(n) && !isPlainTable(n));
  run('nodes', sample(nodes, LIMITS.nodes, rand).map((n) => ({ n, report: { id: n.id, file: n.file, line: n.line } })), (it) => checkNode(reader, it.n));

  const closed = graph.nodes.filter(isClosed);
  run('nodesClosedGeneric', sample(closed, 200, rand).map((n) => ({ n, report: { id: n.id, file: n.file, line: n.line } })), (it) => checkClosed(reader, it.n));
  const joinT = graph.nodes.filter((n) => !isClosed(n) && isJoinTable(n));
  run('nodesJoinTable', sample(joinT, 200, rand).map((n) => ({ n, report: { id: n.id, file: n.file, line: n.line } })), (it) => checkJoinTable(reader, proj, it.n));
  const plain = graph.nodes.filter(isPlainTable);
  run('nodesUndeclaredTable', sample(plain, 200, rand).map((n) => ({ n, report: { id: n.id, file: n.file, line: n.line } })), (it) => checkPlainTable(proj, reader, it.n));
  result.totals = { available: { calls: calls.length, routes: routes.length, readsWrites: rw.length, nodes: nodes.length, nodesClosedGeneric: closed.length, nodesJoinTable: joinT.length, nodesUndeclaredTable: plain.length } };
  // An empty sample is not a pass: a graph without nodes or without calls edges has nothing to prove.
  result.ok = ['calls', 'routes', 'readsWrites', 'nodes', 'nodesClosedGeneric', 'nodesJoinTable', 'nodesUndeclaredTable'].every((k) => result[k].fail === 0) && result.nodes.checked > 0 && result.calls.checked > 0;
  return result;
}

function print(r, label) {
  console.log(`precision ${label || ''}`);
  for (const k of ['calls', 'routes', 'readsWrites', 'nodes', 'nodesClosedGeneric', 'nodesJoinTable', 'nodesUndeclaredTable']) {
    const x = r[k];
    const extra = k === 'readsWrites' ? ` (strong ${x.strong}, pathJoin ${x.pathJoin}, weak ${x.weak})` : k === 'routes' ? ` (viaConstant ${x.viaConstant})` : '';
    const rate = x.checked ? ((100 * x.pass) / x.checked).toFixed(1) + '%' : 'n/a';
    console.log(`  ${k.padEnd(12)} checked ${x.checked} of ${r.totals.available[k]}: pass ${x.pass}, fail ${x.fail}${extra} -> ${rate}`);
    for (const f of x.failures) console.log(`      FAIL ${f.file || ''}:${f.line || ''} ${f.why}${f.id ? ' [' + f.id + ']' : ''}${f.from ? ' [' + f.from + ' -> ' + f.to + ']' : ''}`);
  }
}

if (require.main === module) {
  const args = process.argv.slice(2);
  const opt = (name) => { const i = args.indexOf(name); return i >= 0 ? args[i + 1] : null; };
  const pos = args.filter((a, i) => !a.startsWith('--') && !(i > 0 && args[i - 1].startsWith('--')));
  if (pos.length < 2) { console.error('usage: node precision.js <graph.json> <projectRoot> [--out file.json] [--seed N]'); process.exit(2); }
  const graph = JSON.parse(fs.readFileSync(pos[0], 'utf8'));
  const r = precision(graph, pos[1], { seed: Number(opt('--seed')) || 1 });
  print(r, pos[0]);
  if (opt('--out')) fs.writeFileSync(opt('--out'), JSON.stringify(r, null, 2));
  process.exit(r.ok ? 0 : 1);
}
module.exports = { precision, stripComments, print };
