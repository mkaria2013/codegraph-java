'use strict';
/**
 * Checks the ground-truth files questions-<name>.json against the cloned source.
 * For each expected fact: the file exists, the line exists, and the first 40 characters of the evidence text are on that line
 * or the 3 lines after it (white space ignored). Run: node bench/check-questions.js [target ...]. Exit code 1 if a fact does not match.
 */
const fs = require('fs');
const path = require('path');
const { target, namesFromArgs } = require('./lib');

const squash = (s) => s.replace(/\s+/g, '');
let bad = 0, total = 0;
for (const name of namesFromArgs(process.argv.slice(2))) {
  const t = target(name);
  const q = JSON.parse(fs.readFileSync(path.join(__dirname, `questions-${name}.json`), 'utf8'));
  if (q.questions.length !== 10) { console.log(`${name}: ${q.questions.length} questions, expected 10`); bad++; }
  for (const x of q.questions) for (const e of x.expected) {
    total++;
    let text; try { text = fs.readFileSync(path.join(t.clone, e.file), 'utf8').replace(/\r\n?/g, '\n').split('\n'); } catch { console.log(`${x.id}: file missing ${e.file}`); bad++; continue; }
    if (!(e.line >= 1 && e.line <= text.length)) { console.log(`${x.id}: line ${e.line} outside ${e.file}`); bad++; continue; }
    if (/^file /.test(e.evidence)) continue;
    const core = squash(e.evidence.split('  (')[0].replace(/\.\.\.$/, '')).slice(0, 40);
    const window = squash(text.slice(e.line - 1, e.line + 3).join('\n'));
    if (!window.includes(core)) { console.log(`${x.id}: evidence not at ${e.file}:${e.line}: ${e.evidence.slice(0, 60)}`); bad++; }
  }
  console.log(`${name}: ${q.questions.length} questions checked`);
}
console.log(`${total} facts checked, ${bad} problems`);
process.exit(bad ? 1 : 0);
