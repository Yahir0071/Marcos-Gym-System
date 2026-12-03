const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.resolve(__dirname, '../../main/resources/templates');
const expected = {
    'login.html': {password: [true, false]},
    'register.html': {password: [true, true], confirmPassword: [false, false]},
    'fragments/profile-security-password.html': {'request-current': [true, false], 'password-new': [true, true], 'password-confirm': [false, false]},
    'fragments/profile-security-two-step.html': {actual: [true, false]},
    'password-recovery/flow.html': {'new-password': [true, true], 'confirm-password': [false, false]},
    'admin/socios.html': {regSocioPassword: [true, true]},
    'tecnico/cuentas.html': {password: [true, true]}
};
for (const [file, fields] of Object.entries(expected)) {
    const html = fs.readFileSync(path.join(root, file), 'utf8');
    for (const [id, [eye, meter]] of Object.entries(fields)) {
        const input = [...html.matchAll(/<input\b[^>]*>/g)].map(m => m[0]).find(tag => tag.includes(`id="${id}"`));
        assert.ok(input?.includes('type="password"'), `${file}: ${id} is masked by default`);
        assert.equal(html.includes(`password-toggle :: toggle('${id}')`), eye, `${file}: ${id} eye`);
        const target = input.match(/data-strength-target="([^"]+)"/)?.[1];
        assert.equal(Boolean(target), meter, `${file}: ${id} meter`);
        if (target) assert.ok(html.includes(`password-strength :: strength('${target}')`));
    }
}
for (const [page, fragment] of Object.entries({
    'cliente/seguridad.html': 'password', 'admin/seguridad-password.html': 'password',
    'settings-two-step.html': 'two-step', 'admin/seguridad-two-step.html': 'two-step'
})) {
    const html = fs.readFileSync(path.join(root, page), 'utf8');
    assert.ok(html.includes(`fragments/profile-security-${fragment} :: form`), page);
}
console.log('PASS: all rendered password-field declarations checked');
