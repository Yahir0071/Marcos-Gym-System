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

test('registration keeps the required checkbox and label in the same layout row', () => {
    const markup = read('templates/register.html');
    assert.match(markup, /class="form-check d-flex align-items-start gap-2[^>]+>\s*<input[^>]+id="termsCheck"[^>]+required[^>]*>\s*<label[^>]+for="termsCheck"/);
});

test('receipt uses its own theme and labels its four column headers', () => {
    const markup = read('templates/cliente/boleta-venta.html');
    assert.match(markup, /class="table receipt-items /);
    assert.doesNotMatch(markup, /table-dark/);
    assert.equal((markup.match(/<th scope="col"/g) ?? []).length, 4);
});

test('staff inventory and public home reuse product cards without replacing role-specific actions', () => {
    const staff = read('templates/admin/productos.html');
    const home = read('templates/public/inicio.html');
    for (const markup of [staff, home]) assert.match(markup, /fragments\/product-card :: card\(/);
    assert.doesNotMatch(staff, /filterable-table/);
    assert.ok(staff.includes("/admin/productos/cambiar-estado") && staff.includes("btn-edit-producto"));
    assert.match(staff, /hasRole\('RECEPCION'\)[^>]+>SOLO LECTURA/);
    assert.match(home, /\/detalle-producto\(id=\$\{prod.id\}\)/);
});

test('profile is the first link of each role and technical pages use the shared sidebar', () => {
    const staff = read('templates/admin/fragments.html');
    for (const [label, route] of [['Menú de gestor técnico', '/tecnico/perfil'], ['Menú operativo y administrativo', '/admin/perfil']]) {
        const nav = staff.split(`aria-label="${label}"`)[1].split('</nav>')[0];
        assert.ok(nav.match(/<a\b[^>]+>/)?.[0].includes(route), label);
    }
    assert.match(read('templates/fragments/cliente-sidebar.html').match(/<nav\b[\s\S]*?<a\b[^>]+>/)[0], /\/cliente\/perfil/);
    assert.match(read('templates/tecnico/cuentas.html'), /admin\/fragments :: layout\(.*'cuentas'/);
});
