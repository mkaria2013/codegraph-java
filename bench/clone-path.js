'use strict';
/** Prints the clone folder of a target. Used by run-all.sh. */
const { TARGETS } = require('./targets');
const t = TARGETS[process.argv[2]];
if (!t) { console.error('unknown target ' + process.argv[2]); process.exit(1); }
console.log(t.clone);
