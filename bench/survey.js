'use strict';
/**
 * Survey of the cloned projects: sha, number of .java files and lines, and counts of Spring / JPA / Hibernate / MyBatis markers.
 * Run: node bench/survey.js [target ...]   Writes out/survey.json. Only reads text of tracked .java files. Runs no project code.
 */
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');
const { target, namesFromArgs, outFile } = require('./lib');

const MARKERS = {
  restController: /@RestController\b/g, controller: /@Controller\b/g, jaxrsPath: /@Path\s*\(/g,
  requestMapping: /@(?:Request|Get|Post|Put|Delete|Patch)Mapping\b/g,
  service: /@Service\b/g, repositoryAnno: /@Repository\b/g, entity: /@Entity\b/g,
  dataRepository: /\bextends\s+(?:\w+\.)*(?:Jpa|Crud|PagingAndSorting|Reactive\w*)?Repository\s*</g,
  query: /@Query\b/g, jdbcTemplate: /\b(?:Named)?JdbcTemplate\b/g, entityManager: /\bEntityManager\b/g,
  mybatis: /org\.apache\.ibatis|org\.mybatis/g, mapstructMapper: /import\s+org\.mapstruct\.Mapper\b/g, hibernateImport: /import\s+org\.hibernate\./g,
  jpaImport: /import\s+(?:javax|jakarta)\.persistence\./g, transactional: /@Transactional\b/g,
  springBootApp: /@SpringBootApplication\b/g, testAnno: /@Test\b/g, lombok: /import\s+lombok\./g,
};

function survey(name) {
  const t = target(name);
  const git = (...a) => execFileSync('git', ['-C', t.clone, ...a], { encoding: 'utf8', maxBuffer: 1 << 28 });
  const sha = git('rev-parse', 'HEAD').trim();
  const tracked = git('ls-files', '-z').split('\0').filter(Boolean);
  const java = tracked.filter((f) => f.endsWith('.java'));
  const counts = Object.fromEntries(Object.keys(MARKERS).map((k) => [k, 0]));
  let lines = 0;
  for (const f of java) {
    let text; try { text = fs.readFileSync(path.join(t.clone, f), 'utf8'); } catch { continue; }
    lines += text.split('\n').length;
    for (const [k, re] of Object.entries(MARKERS)) counts[k] += (text.match(re) || []).length;
  }
  const mapperXml = tracked.filter((f) => /Mapper\.xml$/.test(f)).length;
  const sqlFiles = tracked.filter((f) => /\.sql$/i.test(f)).length;
  const modules = tracked.filter((f) => /(^|\/)(pom\.xml|build\.gradle(\.kts)?)$/.test(f)).length;
  const testJava = java.filter((f) => /(^|\/)src\/test\//.test(f)).length;
  const commits = Number(git('rev-list', '--count', 'HEAD').trim());
  return { name, ref: t.ref, url: t.url, sha, javaFiles: java.length, javaLines: lines, testJavaFiles: testJava, buildFiles: modules, mapperXml, sqlFiles, commitsInClone: commits, counts };
}

if (require.main === module) {
  const names = namesFromArgs(process.argv.slice(2));
  const all = {};
  for (const n of names) { all[n] = survey(n); console.log(JSON.stringify(all[n])); }
  fs.writeFileSync(outFile(target(names[0]), 'survey.json').replace(/[^/]*$/, 'survey.json'), JSON.stringify(all, null, 2));
}
module.exports = { survey };
