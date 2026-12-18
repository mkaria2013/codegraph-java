'use strict';
/** Builds selftest/good-graph.json (all facts right) and bad-graph.json (one wrong fact of each kind). */
const fs = require('fs');
const N = (id, name, cls, kind, file, line, lineEnd, extra = {}) => ({ id, name, cls, ns: 'demo', layer: 'Other', kind, file, line, lineEnd, route: null, role: null, summary: null, hash: 'X', ...extra });
const F = (n) => `src/main/java/demo/${n}.java`;
const nodes = [
  N('demo.OwnerController', 'OwnerController', 'demo.OwnerController', 'Type', F('OwnerController'), 5, 17, { layer: 'Api' }),
  N('demo.OwnerController.pets(int)', 'pets', 'demo.OwnerController', 'Method', F('OwnerController'), 13, 16, { layer: 'Api', route: '/api/owners/{ownerId}/pets' }),
  N('demo.OwnerService', 'OwnerService', 'demo.OwnerService', 'Type', F('OwnerService'), 4, 17, { layer: 'Service' }),
  N('demo.OwnerService.findPets(int)', 'findPets', 'demo.OwnerService', 'Method', F('OwnerService'), 11, 13, { layer: 'Service' }),
  N('demo.OwnerService.other()', 'other', 'demo.OwnerService', 'Method', F('OwnerService'), 15, 17, { layer: 'Service' }),
  N('demo.OwnerService..ctor(demo.OwnerRepository)', '.ctor', 'demo.OwnerService', 'Method', F('OwnerService'), 7, 9, { layer: 'Service' }),
  N('demo.OwnerRepository.findByName(java.lang.String)', 'findByName', 'demo.OwnerRepository', 'Method', F('OwnerRepository'), 5, 5, { layer: 'Repository' }),
  N('table:owners', 'owners', 'Owner', 'Table', F('Owner'), 5, 7, { layer: 'Table' }),
];
const good = [
  { from: 'demo.OwnerController.pets(int)', to: 'demo.OwnerService.findPets(int)', type: 'calls' },
  { from: 'demo.OwnerService.findPets(int)', to: 'demo.OwnerRepository.findByName(java.lang.String)', type: 'calls' },
  { from: 'demo.OwnerController', to: 'demo.OwnerController.pets(int)', type: 'contains' },
  { from: 'demo.OwnerRepository.findByName(java.lang.String)', to: 'table:owners', type: 'reads' },
];
// findPets calls repo.findById, not findByName: this edge is wrong on purpose.
const bad = { from: 'demo.OwnerService.findPets(int)', to: 'demo.OwnerRepository.findByName(java.lang.String)', type: 'calls' };
const goodEdges = [good[0], { from: 'demo.OwnerService.findPets(int)', to: 'demo.OwnerService.other()', type: 'calls' }].slice(0, 1)
  .concat([good[2], good[3]]);
const wrongCall = { from: 'demo.OwnerController.pets(int)', to: 'demo.OwnerService.other()', type: 'calls' };
const wrongRW = { from: 'demo.OwnerService.other()', to: 'table:owners', type: 'writes' };
const wrongRoute = N('demo.OwnerController.pets2(int)', 'pets', 'demo.OwnerController', 'Method', F('OwnerController'), 13, 16, { layer: 'Api', route: '/api/vets/{id}/pets' });
const wrongNode = N('demo.OwnerService.ghost()', 'ghost', 'demo.OwnerService', 'Method', F('OwnerService'), 15, 17, { layer: 'Service' });
const mk = (n, e) => ({ meta: { language: 'java' }, nodes: n, edges: e, commits: [] });
// Cases a, b, c (true and false).
const lineOf = (file, re) => fs.readFileSync(`${__dirname}/project/src/main/java/demo/${file}.java`, 'utf8').split('\n').findIndex((l) => re.test(l)) + 1;
const RR = 'demo.ReviewRepository';
const mAll = [
  N(RR + '.findWithDescription(java.lang.Long)', 'findWithDescription', RR, 'Method', F('ReviewRepository'), 4, 5, { layer: 'Repository' }),
  N(RR + '.findWithConstant(java.lang.Long)', 'findWithConstant', RR, 'Method', F('ReviewRepository'), 7, 8, { layer: 'Repository' }),
  N('table:PRODUCT_REVIEW_DESCRIPTION', 'PRODUCT_REVIEW_DESCRIPTION', 'ProductReviewDescription', 'Table', F('ProductReviewDescription'), 5, 7, { layer: 'Table' }),
];
const priceNode = N('table:PRODUCT_REVIEW_PRICE', 'PRODUCT_REVIEW_PRICE', 'Nothing', 'Table', F('ProductReviewDescription'), 5, 7, { layer: 'Table' });
const aTrue = [
  { from: RR + '.findWithDescription(java.lang.Long)', to: 'table:PRODUCT_REVIEW_DESCRIPTION', type: 'reads' },
  { from: RR + '.findWithConstant(java.lang.Long)', to: 'table:PRODUCT_REVIEW_DESCRIPTION', type: 'reads' },
];
const aFalse = { from: RR + '.findWithDescription(java.lang.Long)', to: 'table:PRODUCT_REVIEW_PRICE', type: 'reads' };
const bTrue = N('demo.RpcController.oneway(int)', 'oneway', 'demo.RpcController', 'Method', F('RpcController'), 7, 9, { layer: 'Api', route: '/api/rpc/oneway/{id}' });
const bFalse = N('demo.RpcController.oneway2(int)', 'oneway', 'demo.RpcController', 'Method', F('RpcController'), 7, 9, { layer: 'Api', route: '/api/vets/oneway/{id}' });
const cTrue = [
  N('org.springframework.data.jpa.repository.JpaRepository<demo.ProductReview, java.lang.Long>.save(S)', 'save', RR, 'Method', F('ReviewRepository'), lineOf('ReviewRepository', /interface ReviewRepository/), lineOf('ReviewRepository', /interface ReviewRepository/), { layer: 'Repository', role: 'closed-generic' }),
  N('table:REVIEW_TAG', 'REVIEW_TAG', '', 'Table', F('ProductReview'), lineOf('ProductReview', /public class ProductReview/), lineOf('ProductReview', /public class ProductReview/), { layer: 'Table', summary: 'Table REVIEW_TAG (join table)' }),
];
const cFalse = [
  N('org.springframework.data.jpa.repository.JpaRepository<demo.ProductReview, java.lang.Long>.delete(T)', 'delete', RR, 'Method', F('ReviewRepository'), 5, 5, { layer: 'Repository', role: 'closed-generic' }),
  N('table:REVIEW_FAKE', 'REVIEW_FAKE', '', 'Table', F('ProductReview'), 11, 11, { layer: 'Table', summary: 'Table REVIEW_FAKE (join table)' }),
];
fs.writeFileSync(`${__dirname}/cases-good-graph.json`, JSON.stringify(mk([...nodes, ...mAll, bTrue, cTrue[0], cTrue[1]], [...goodEdges, ...aTrue]), null, 1));
fs.writeFileSync(`${__dirname}/cases-bad-graph.json`, JSON.stringify(mk([...nodes, ...mAll, priceNode, bFalse, ...cFalse], [...goodEdges, aFalse]), null, 1));

fs.writeFileSync(`${__dirname}/good-graph.json`, JSON.stringify(mk(nodes, goodEdges), null, 1));
fs.writeFileSync(`${__dirname}/bad-graph.json`, JSON.stringify(mk([...nodes, wrongRoute, wrongNode], [...goodEdges, wrongCall, wrongRW]), null, 1));
