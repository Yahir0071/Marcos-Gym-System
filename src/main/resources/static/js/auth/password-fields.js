import { initPasswordStrength } from './password-strength.js';

for (const button of document.querySelectorAll('[data-password-toggle]')) {
    const field = document.getElementById(button.getAttribute('aria-controls'));
    if (field?.type !== 'password') continue;
    field.spellcheck = false;
    const icon = button.querySelector('i');
    button.hidden = false;
    function setVisible(visible) {
        field.type = visible ? 'text' : 'password';
        button.setAttribute('aria-pressed', String(visible));
        if (icon) {
            icon.classList.toggle('fa-eye', !visible);
            icon.classList.toggle('fa-eye-slash', visible);
        }
    }
    button.addEventListener('click', () => setVisible(field.type === 'password'));
    document.addEventListener('hide.bs.modal', event => {
        if (event.target.contains(button)) setVisible(false);
    });
}
initPasswordStrength();
