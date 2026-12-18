'use strict';
/**
 * The benchmark projects. One entry per project.
 * `clone` is the project root that the extractor reads. `graph` is the graph file that the extractor writes.
 * `eshop` is the .NET reference. It only serves to check the scripts (lang "cs"). It is not in ALL.
 */
const path = require('path');

const ROOT = process.env.BENCH_JAVA_DIR || path.resolve(__dirname, '..', '..', 'bench-java').replace(/\\/g, '/');
const OUT = process.env.BENCH_OUT || path.posix.join(ROOT, 'out');
const CG = process.env.CODEGRAPH_REPO || path.resolve(__dirname, '..', '..', 'codegraph-forge').replace(/\\/g, '/');

const mk = (name, product, source, dir, ref, url) => ({
  name, product, source, lang: 'java', ref, url,
  clone: `${ROOT}/${dir}`,
  graph: `${OUT}/${name}-graph.json`,
});

const TARGETS = {
  petclinic: mk('petclinic', 'petclinic', 'petclinic-main', 'spring-petclinic', 'default branch', 'https://github.com/spring-projects/spring-petclinic'),
  fineract: mk('fineract', 'fineract', 'fineract-main', 'fineract', '1.16.1', 'https://github.com/apache/fineract'),
  thingsboard: mk('thingsboard', 'thingsboard', 'thingsboard-main', 'thingsboard', 'v4.4.2', 'https://github.com/thingsboard/thingsboard'),
  shopizer: mk('shopizer', 'shopizer', 'shopizer-main', 'shopizer', 'v3.2.5', 'https://github.com/shopizer-ecommerce/shopizer'),
  eshop: {
    name: 'eshop', product: 'eshop', source: 'eshop-web', lang: 'cs', ref: 'reference', verifyOnly: true,
    clone: process.env.ESHOP_CLONE || `${ROOT}/eShopOnWeb`,
    graph: `${CG}/src/sample/eshop-graph.json`,
  },
};

const ALL = Object.values(TARGETS).filter((t) => !t.verifyOnly).map((t) => t.name);

module.exports = { TARGETS, ALL, ROOT, OUT, CG };
