(() => {
    let dialog;
    let pending = false;

    function confirmAction(message) {
        if (!dialog) {
            dialog = document.createElement('dialog');
            dialog.className = 'energy-dialog';
            dialog.setAttribute('aria-labelledby', 'energy-dialog-title');
            dialog.setAttribute('aria-describedby', 'energy-dialog-message');
            dialog.innerHTML = `
                <h2 id="energy-dialog-title">Confirmar acción</h2>
                <p id="energy-dialog-message"></p>
                <form method="dialog" class="energy-dialog-actions">
                    <button class="btn-secondary" value="cancel" autofocus>Volver</button>
                    <button class="btn-primary" value="accept">Confirmar</button>
                </form>`;
            document.body.append(dialog);
        }
        if (pending) return Promise.resolve(false);
        dialog.querySelector('p').textContent = message;
        dialog.returnValue = '';
        return new Promise(resolve => {
            dialog.showModal();
            pending = true;
            dialog.addEventListener('close', () => {
                pending = false;
                resolve(dialog.returnValue === 'accept');
            }, { once: true });
        });
    }

    window.energyConfirm = confirmAction;
    const approved = new WeakSet();
    document.addEventListener('submit', async event => {
        const form = event.target;
        if (!form.matches('form[data-confirm]') || approved.has(form)) return;
        event.preventDefault();
        if (!await confirmAction(form.dataset.confirm)) return;
        approved.add(form);
        try {
            form.requestSubmit(event.submitter ?? undefined);
        } finally {
            approved.delete(form);
        }
    });
})();
