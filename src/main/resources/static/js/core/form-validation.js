(() => {
    const controls = 'input, select, textarea';
    const edited = new WeakSet();
    const errors = new Map();
    let nextId = 0;
    let firstInvalid;
    let focusQueued = false;

    const isField = field => field instanceof Element && field.matches(controls);
    const visible = field => field.isConnected && field.getClientRects().length > 0
        && getComputedStyle(field).visibility === 'visible';

    function messageFor(field) {
        const v = field.validity;
        if (v.customError) return field.validationMessage;
        if (v.badInput) return 'Ingresa un valor válido.';
        if (v.valueMissing) {
            if (field.type === 'email') return 'Ingresa tu correo electrónico.';
            if (field.type === 'password' || field.autocomplete.endsWith('-password')) return 'Ingresa tu contraseña.';
            if (field.type === 'checkbox') return 'Marca esta casilla para continuar.';
            if (field.type === 'radio' || field instanceof HTMLSelectElement) return 'Selecciona una opción.';
            if (field.type === 'file') return 'Selecciona un archivo.';
            return 'Completa este campo.';
        }
        if (v.typeMismatch && field.type === 'email') return 'Ingresa un correo válido, por ejemplo: cliente@ejemplo.com.';
        if (v.typeMismatch && field.type === 'url') return 'Ingresa una dirección web válida, por ejemplo: https://ejemplo.com.';
        if (v.tooShort) return `Ingresa al menos ${field.minLength} caracteres.`;
        if (v.tooLong) return `Ingresa como máximo ${field.maxLength} caracteres.`;
        if (v.rangeUnderflow && field.type === 'number') return `Ingresa un número mayor o igual a ${field.min}.`;
        if (v.rangeOverflow && field.type === 'number') return `Ingresa un número menor o igual a ${field.max}.`;
        if (v.stepMismatch && field.type === 'number' && field.step) return `Usa incrementos de ${field.step} desde ${field.min || field.defaultValue || '0'}.`;
        if (v.patternMismatch) return field.title || 'Usa el formato indicado para este campo.';
        return field.validationMessage || 'Revisa el valor de este campo.';
    }

    function radioGroup(field) {
        if (field.type !== 'radio' || !field.name) return [field];
        const candidates = field.form?.elements || field.getRootNode().querySelectorAll('input[type="radio"]');
        return [...candidates].filter(candidate => candidate.type === 'radio'
            && candidate.name === field.name && candidate.form === field.form && candidate.willValidate && visible(candidate));
    }

    function anchor(field) {
        const group = field.closest('.input-group, .form-check, [data-validation-group]');
        if (group && group !== field.form && !group.contains(field.form)) return group;
        const parent = field.parentElement;
        if (parent) {
            const style = getComputedStyle(parent);
            if (style.display.includes('flex') && style.flexDirection.startsWith('row')) return parent;
        }
        return field;
    }

    function clear(entry) {
        entry.node.remove();
        for (const [member, previous] of entry.members) {
            const descriptions = (member.getAttribute('aria-describedby') || '').split(/\s+/).filter(id => id && id !== entry.node.id);
            if (descriptions.length) member.setAttribute('aria-describedby', descriptions.join(' '));
            else member.removeAttribute('aria-describedby');
            if (previous === null) member.removeAttribute('aria-invalid');
            else member.setAttribute('aria-invalid', previous);
            member.removeAttribute('data-inline-invalid');
            errors.delete(member);
        }
    }

    function show(field, announce = false) {
        const members = radioGroup(field);
        const existing = members.map(member => errors.get(member)).find(Boolean);
        const message = messageFor(field);
        if (existing) {
            if (existing.text.textContent === message) return false;
            existing.text.textContent = message;
            if (announce) announceError(message);
            return true;
        }
        const node = document.createElement('p');
        node.className = 'field-validation-error';
        do { node.id = `field-validation-${++nextId}`; } while (document.getElementById(node.id));
        const icon = document.createElement('span');
        icon.className = 'field-validation-icon';
        icon.setAttribute('aria-hidden', 'true');
        icon.textContent = '!';
        const text = document.createElement('span');
        text.textContent = message;
        node.append(icon, text);
        anchor(members.at(-1) || field).after(node);
        const entry = {node, text, members: new Map()};
        for (const member of members) {
            entry.members.set(member, member.getAttribute('aria-invalid'));
            const description = member.getAttribute('aria-describedby');
            member.setAttribute('aria-describedby', description ? `${description} ${node.id}` : node.id);
            member.setAttribute('aria-invalid', 'true');
            member.setAttribute('data-inline-invalid', '');
            errors.set(member, entry);
        }
        if (announce) announceError(message);
        return true;
    }

    let liveRegion;
    function announceError(message) {
        liveRegion.textContent = message;
    }

    document.addEventListener('invalid', event => {
        const field = event.target;
        if (!isField(field) || !field.willValidate || event.defaultPrevented) return;
        event.preventDefault();
        if (!visible(field)) return;
        show(field);
        firstInvalid ??= field;
        if (focusQueued) return;
        focusQueued = true;
        // Wait for every native invalid event in this attempt before moving focus.
        setTimeout(() => {
            const first = firstInvalid;
            firstInvalid = null;
            focusQueued = false;
            if (!visible(first) || !first.willValidate || first.validity.valid) return;
            if (document.activeElement === first) announceError(messageFor(first));
            else first.focus();
        });
    }, true);

    function onEdit(event) {
        const field = event.target;
        if (!isField(field)) return;
        edited.add(field);
        const entry = errors.get(field);
        if (entry && (!field.willValidate || field.validity.valid)) clear(entry);
    }
    document.addEventListener('input', onEdit);
    document.addEventListener('change', onEdit);
    document.addEventListener('focusout', event => {
        const field = event.target;
        if (edited.has(field) && field.willValidate && !field.validity.valid && visible(field)) show(field, true);
    });
    document.addEventListener('reset', event => {
        for (const field of event.target.elements || []) edited.delete(field);
        for (const [field, entry] of errors) if (field.form === event.target) clear(entry);
    });

    liveRegion = document.createElement('div');
    liveRegion.className = 'field-validation-status';
    liveRegion.setAttribute('role', 'status');
    document.body.append(liveRegion);

    // Conditional fields and reused dialogs can change without dispatching input events.
    new MutationObserver(() => {
        for (const [field, entry] of errors) {
            if (!entry.node.isConnected || !field.willValidate || !visible(field) || field.validity.valid) clear(entry);
        }
    }).observe(document.body, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['class', 'style', 'hidden', 'disabled', 'required', 'open', 'value']
    });
})();
