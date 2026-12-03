const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../../main/resources');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
const sources = dir => fs.readdirSync(path.join(root, dir), { recursive: true })
    .filter(file => /(?<!\.min)\.(?:html|js)$/.test(file)).map(file => `${dir}/${file}`);

test('first-party confirmations do not call native browser prompts', () => {
    const files = [...sources('templates'), ...sources('static/js')];
    assert.deepEqual(files.filter(file => /(?<![\w$.])(?:window\.)?(?:alert|confirm|prompt)\s*\(/.test(read(file))), []);
    for (const file of ['fragments/base', 'admin/fragments']) {
        assert.match(read(`templates/${file}.html`), /\/js\/core\/energy-dialog\.js/);
    }
    assert.match(read('templates/cliente/mis-reservas.html'), /data-confirm=/);
});
