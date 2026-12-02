/**
 * auth/login.js - Energy Gym Authentication Interactions
 * Responsabilidad: Control accesible de visibilidad de contraseña y validación básica de formulario.
 */

export function initLoginControls() {
    startLoginCountdown();
    const togglePassBtn = document.getElementById("togglePasswordBtn");

    if (togglePassBtn) {
        togglePassBtn.setAttribute("aria-pressed", "false");
        togglePassBtn.setAttribute("aria-label", "Mostrar contraseña");

        togglePassBtn.addEventListener("click", function () {
            const passInput = document.getElementById("password");
            const icon = this.querySelector("i");
            if (!passInput) return;

            if (passInput.type === "password") {
                passInput.type = "text";
                this.setAttribute("aria-pressed", "true");
                this.setAttribute("aria-label", "Ocultar contraseña");
                if (icon) icon.className = "fa-regular fa-eye-slash";
            } else {
                passInput.type = "password";
                this.setAttribute("aria-pressed", "false");
                this.setAttribute("aria-label", "Mostrar contraseña");
                if (icon) icon.className = "fa-regular fa-eye";
            }
        });
    }
}

function startLoginCountdown() {
    const timer = document.getElementById("loginCountdown");
    const notice = document.getElementById("loginLockNotice");
    const fields = document.getElementById("loginFields");
    const availability = document.getElementById("loginAvailability");
    const seconds = Number(timer?.dataset.seconds);
    if (!timer || !notice || !fields || !availability || !Number.isFinite(seconds) || seconds <= 0) return;

    const deadline = performance.now() + seconds * 1000;
    const interval = window.setInterval(() => {
        const remaining = Math.max(0, Math.ceil((deadline - performance.now()) / 1000));
        if (remaining === 0) {
            window.clearInterval(interval);
            notice.hidden = true;
            fields.disabled = false;
            availability.textContent = "Ya puedes volver a intentar iniciar sesión.";
            return;
        }
        const minutes = String(Math.floor(remaining / 60)).padStart(2, "0");
        timer.textContent = `${minutes}:${String(remaining % 60).padStart(2, "0")}`;
    }, 250);
}
