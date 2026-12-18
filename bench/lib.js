'use strict';
/**
 * Shared helpers. Reuses the .NET benchmark library (store loader, hash index) and adds language profiles.
 * A profile has the few rules that depend on the language: source extension, hub names to skip,
 * which members are "code", what an endpoint file looks like, and which kinds count as members.
 * Profile "cs" reproduces the .NET scripts exactly, so that the scripts can be checked with the eshop graph.
 */
const fs = require('fs');
const path = require('path');
const { TARGETS, ALL, OUT, CG } = require('./targets');
const net = require(`${CG}/scripts/bench/lib`);

const GENERIC_JAVA = new Set([
  'toString', 'equals', 'hashCode', 'get', 'set', 'add', 'remove', 'clear', 'contains', 'size', 'close', 'open', 'read', 'write',
  'create', 'delete', 'update', 'run', 'start', 'stop', 'parse', 'execute', 'main', 'init', 'build', 'reset', 'next', 'find', 'map',
  'select', 'value', 'name', 'type', 'index', 'item', 'items', 'length', 'put', 'save', 'findAll', 'findById', 'isEmpty', 'iterator',
  'valueOf', 'values', 'compareTo', 'clone', 'copy', 'apply', 'accept', 'test', 'handle', 'process', 'validate', 'getId', 'setId',
  'getName', 'setName', 'builder', 'of', 'from', 'to', 'log', 'info', 'debug', 'error', 'warn', 'trace',
]);
const ACCESSOR = /^(get|set|is)[A-Z0-9_]/;

const PROFILES = {
  cs: {
    ext: /\.(cs|cshtml|razor)$/i,
    skipDirs: new Set(['obj', 'bin', '.git', 'node_modules', '.vs', 'packages']),
    memberKinds: new Set(['Method', 'Property', 'Constructor']),
    generic: net.GENERIC,
    isCode: (n) => n.layer !== 'Test' && /\.(cs|cshtml|razor)$/i.test(n.file || ''),
    hubOk: () => true,
    endpointFile: /(Controller|Endpoint|Model)s?\.cs$|\.cshtml\.cs$/,
    endpointLayers: ['Controller', 'Api', 'Page'],
    controllerTypeRe: /(Controller|Model)$/,
    featureSuffix: /(Controller|Model|Page|Endpoint|Service)$/,
    searchName: (n) => n.name,
  },
  java: {
    ext: /\.java$/i,
    skipDirs: new Set(['target', 'build', 'out', '.git', 'node_modules', '.gradle', '.idea', '.mvn']),
    memberKinds: new Set(['Method']),
    generic: GENERIC_JAVA,
    isCode: (n) => n.layer !== 'Test' && /\.java$/i.test(n.file || ''),
    // A plain getter or setter of a model class is not a fair "who calls X" question.
    hubOk: (n) => n.name !== '.ctor' && !(ACCESSOR.test(n.name) && (n.layer === 'Model' || n.layer === 'Other')),
    endpointFile: /(Controller|Resource|Endpoint|Api|Rest|Handler)s?\.java$/,
    endpointLayers: ['Controller', 'Api', 'Page'],
    controllerTypeRe: /(Controller|Resource|Endpoint|Api|Rest)$/,
    featureSuffix: /(Controller|Resource|Endpoint|Api|Rest|Service)$/,
    // A constructor is found in source by the class name.
    searchName: (n) => (n.name === '.ctor' ? n.cls.split('.').pop() : n.name),
  },
};

const profile = (t) => PROFILES[t.lang];
const target = (name) => { const t = TARGETS[name]; if (!t) throw new Error(`unknown target ${name}; known: ${Object.keys(TARGETS).join(', ')}`); return t; };
const readGraph = (t) => JSON.parse(fs.readFileSync(t.graph, 'utf8'));
const outFile = (t, suffix) => { fs.mkdirSync(OUT, { recursive: true }); return `${OUT}/${t.name}-${suffix}`; };
const loadStore = net.loadStore;

/** Target names from the command line (names, or "all"). */
function namesFromArgs(args) {
  const a = args.filter((x) => !x.startsWith('--'));
  if (!a.length || a.includes('all')) return ALL;
  return a;
}

module.exports = { PROFILES, profile, target, readGraph, outFile, loadStore, namesFromArgs, median: net.median, mean: net.mean, OUT, CG, ALL, TARGETS };
