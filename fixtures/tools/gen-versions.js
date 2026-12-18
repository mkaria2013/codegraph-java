// Builds fixtures/java-versions.expected.json. Run: node fixtures/tools/gen-versions.js
const fs = require('fs'), path = require('path');
const D = path.join(__dirname, '..', 'java-versions');
const nodes = [], edges = [];
function find(file, marker) {
  const ls = fs.readFileSync(path.join(D, file), 'utf8').split(/\r?\n/);
  const hits = ls.map((l, i) => l.includes(marker) ? i + 1 : 0).filter(Boolean);
  if (hits.length !== 1) throw new Error(file + ' ' + marker + ' ' + hits);
  return hits[0];
}
const A = 'src/main/java/versions/';
function n(file, kind, id, marker) {
  const head = kind === 'Method' ? id.slice(0, id.indexOf('(')) : id;
  const cut = head.lastIndexOf('.');
  nodes.push({ id, kind, name: kind === 'Type' ? id.slice(cut + 1) : head.slice(cut + 1), cls: kind === 'Type' ? id : head.slice(0, cut),
    ns: 'versions', file: A + file, line: find(A + file, marker).valueOf() });
}
const e = (from, to, type) => edges.push({ from, to, type });
// fix: find() takes a path relative to D
const f8 = 'Java8Style.java', f17 = 'Java17Features.java', f21 = 'Java21Features.java';
const J8 = 'versions.Java8Style', J17 = 'versions.Java17Features', J21 = 'versions.Java21Features';
n(f8, 'Type', J8, 'public class Java8Style');
n(f8, 'Type', J8 + '.Visitor', 'interface Visitor');
n(f8, 'Method', J8 + '.Visitor.visit(java.lang.String)', 'void visit(String name);');
n(f8, 'Method', J8 + '.sortRaw(java.util.List)', 'public List sortRaw');
n(f8, 'Method', J8 + '.walk(java.util.List<java.lang.String>,' + J8 + '.Visitor)', 'public void walk');
n(f8, 'Method', J8 + '.count(java.util.List<java.lang.String>)', 'public int count');
n(f17, 'Type', J17, 'public class Java17Features');
n(f17, 'Type', J17 + '.Shape', 'public sealed interface Shape');
n(f17, 'Type', J17 + '.Circle', 'public record Circle');
n(f17, 'Type', J17 + '.Square', 'public record Square');
nodes.push({ id: J17 + '.Circle.radius', kind: 'Property', name: 'radius', cls: J17 + '.Circle', ns: 'versions', file: A + f17, line: find(A + f17, 'public record Circle') });
nodes.push({ id: J17 + '.Square.side', kind: 'Property', name: 'side', cls: J17 + '.Square', ns: 'versions', file: A + f17, line: find(A + f17, 'public record Square') });
n(f17, 'Method', J17 + '.area(' + J17 + '.Shape)', 'public double area');
n(f17, 'Method', J17 + '.banner()', 'public String banner()');
n(f17, 'Method', J17 + '.describe(' + J17 + '.Shape)', 'public String describe');
n(f21, 'Type', J21, 'public class Java21Features');
n(f21, 'Type', J21 + '.Point', 'public record Point');
n(f21, 'Type', J21 + '.Line', 'public record Line');
n(f21, 'Method', J21 + '.sumCorners(java.lang.Object)', 'public int sumCorners');
n(f21, 'Method', J21 + '.kind(java.lang.Object)', 'public String kind');
n(f21, 'Method', J21 + '.report(java.lang.Object)', 'public String report');
for (const nd of nodes.slice()) {
  if (nd.kind === 'Type') { const p = nd.id.slice(0, nd.id.lastIndexOf('.')); if (nodes.some(q => q.id === p)) e(p, nd.id, 'contains'); }
  else e(nd.cls, nd.id, 'contains');
}
e(J8 + '.walk(java.util.List<java.lang.String>,' + J8 + '.Visitor)', J8 + '.Visitor.visit(java.lang.String)', 'calls');
e(J8 + '.count(java.util.List<java.lang.String>)', J8 + '.walk(java.util.List<java.lang.String>,' + J8 + '.Visitor)', 'calls');
e(J17 + '.describe(' + J17 + '.Shape)', J17 + '.area(' + J17 + '.Shape)', 'calls');
e(J21 + '.report(java.lang.Object)', J21 + '.kind(java.lang.Object)', 'calls');
e(J21 + '.report(java.lang.Object)', J21 + '.sumCorners(java.lang.Object)', 'calls');
const forbiddenNodes = [
  { id: J8 + '.compare(java.lang.String,java.lang.String)', why: 'Anonymous class method: no node' },
  { id: J8 + '.visit(java.lang.String)', why: 'Anonymous class method: no node' }];
const forbiddenEdges = [
  { from: J8 + '.count(java.util.List<java.lang.String>)', to: J8 + '.Visitor.visit(java.lang.String)', type: 'calls', why: 'The call is in walk, not in count' },
  { from: J17 + '.area(' + J17 + '.Shape)', to: J17 + '.describe(' + J17 + '.Shape)', type: 'calls', why: 'Direction' }];
fs.writeFileSync(path.join(__dirname, '..', 'java-versions.expected.json'),
  JSON.stringify({ nodes, edges, forbiddenEdges, forbiddenNodes, forbiddenNodePrefixes: ['java.'], notes: ['Every file must parse. Record accessor calls (c.radius()) have no node and are not listed.'] }, null, 1) + '\n');
console.log(nodes.length, edges.length);
