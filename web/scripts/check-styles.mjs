// CSS architecture guard: no global priority shortcuts, orphan styles, or repeated selector slots.
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { dirname, resolve, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
const require = createRequire(import.meta.url);
const postcss = require('postcss');
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const src = resolve(root, 'src');
const entry = resolve(src, 'shared/styles/index.css');
const read = file => readFileSync(file, 'utf8');
const walk = dir => readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? walk(resolve(dir, e.name)) : [resolve(dir, e.name)]);
const validLayers = ['base', 'layout', 'components', 'features', 'accessibility'];
const cssEntry = postcss.parse(read(entry), { from: entry });
const declared = cssEntry.nodes.find(n => n.type === 'atrule' && n.name === 'layer');
assert.deepEqual(declared?.params.split(',').map(s => s.trim()), validLayers, 'CSS layer order is fixed');
const imports = [];
for (const node of cssEntry.nodes) {
    if (node.type === 'comment' || node === declared) continue;
    assert(node.type === 'atrule' && node.name === 'import', 'CSS entry contains imports only');
    const match = node.params.match(/^"([^"]+)"(?:\s+layer\((\w+)\))?$/);
    assert(match, `Invalid CSS import: ${node.params}`);
    const file = resolve(dirname(entry), match[1]);
    assert(existsSync(file) && !relative(src, file).startsWith('..'), `Invalid CSS path: ${match[1]}`);
    imports.push({ file, layer: match[2] });
}
assert.equal(imports[0]?.file, resolve(dirname(entry), 'tokens.css'));
assert.equal(imports[0]?.layer, undefined);
assert.equal(new Set(imports.map(x => x.file)).size, imports.length, 'Duplicate CSS import');
assert.deepEqual(new Set(imports.map(x => x.file)), new Set(walk(src).filter(x => x.endsWith('.css') && x !== entry)), 'Orphan stylesheet');
let previous = -1, rules = 0, declarations = 0;
const slots = new Map(), defined = new Set(), refs = [];
for (const [index, { file, layer }] of imports.entries()) {
    const short = relative(src, file).replaceAll('\\', '/');
    assert(!/(^|\/)legacy(?:[/-]|$)|compatibility\.css/.test(short), `Retired stylesheet: ${short}`);
    if (index) {
        const priority = validLayers.indexOf(layer);
        assert(priority >= previous && priority >= 0, `CSS layer order: ${short}`);
        previous = priority;
        if (short.startsWith('features/') || short.startsWith('pages/')) assert.equal(layer, 'features', `Feature owner: ${short}`);
        else assert.notEqual(layer, 'features', `Shared UI cannot be a feature stylesheet: ${short}`);
    }
    const tree = postcss.parse(read(file), { from: file });
    tree.walkDecls(d => {
        declarations++;
        assert(!d.important, `Forced priority forbidden: ${short}:${d.source.start.line}`);
        if (d.prop.startsWith('--')) defined.add(d.prop);
        for (const m of d.value.matchAll(/var\(\s*(--[\w-]+)\s*(\)|,)/g)) if (m[2] === ')') refs.push({ name: m[1], file: short });
    });
    tree.walkRules(r => {
        if (r.parent.type === 'atrule' && r.parent.name === 'keyframes') return;
        rules++;
        assert(!/#[-_a-zA-Z][\w-]*/.test(r.selector), `Use a class, not ID specificity: ${short}: ${r.selector}`);
        const conditions = [];
        for (let p = r.parent; p.type !== 'root'; p = p.parent) conditions.unshift([p.name, p.params.trim().replace(/\s*:\s*/g, ':')]);
        for (const selector of r.selectors) {
            const key = JSON.stringify([conditions, selector.trim().replace(/\s+/g, ' ')]);
            assert(!slots.has(key), `Duplicate selector slot: ${selector} in ${short} and ${slots.get(key)}`);
            slots.set(key, short);
        }
        const props = r.nodes.filter(d => d.type === 'decl').map(d => d.prop);
        assert.equal(props.length, new Set(props).size, `Duplicate declaration: ${short}: ${r.selector}`);
        if (layer === 'features') assert(!r.selectors.some(s => /^\.btn(?:\.(?:primary|soft|ghost|danger|tiny|studio-action))*$|^\.fwork$|^\.select$/.test(s)), `Shared control must have one owner: ${short}`);
    });
}
for (const { name, file } of refs) assert(defined.has(name), `Undefined CSS token ${name} in ${file}`);
assert(read(resolve(src, 'app/main.tsx')).includes("import '../shared/styles/index.css';"));
console.log(`PASS: ${imports.length} stylesheets, ${rules} rule slots, ${declarations} declarations, 0 forced priorities, 0 ID selectors, 0 duplicate selector slots`);
