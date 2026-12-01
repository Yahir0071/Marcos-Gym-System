const labels = ["", "Muy débil", "Débil", "Aceptable", "Fuerte", "Muy fuerte"];
const advice = ["", "Evita las contraseñas comunes y las secuencias.",
    "Mejor usa una frase más larga.", "Agrega otra palabra poco predecible.",
    "Usa una contraseña distinta para cada cuenta.", "No reutilices esta contraseña en otra cuenta."];

export function estimatePasswordStrength(value) {
    if (!value) return 0;
    const compact = value.toLowerCase().normalize("NFD").replace(/\p{M}/gu, "").replace(/[^a-z0-9]/g, "");
    if (value.length < 6 || /^(?:password|contrasena|qwerty|admin|123456|energygym)\d*$/.test(compact)
            || /^(.)\1+$/u.test(value) || (compact && /^\d+$/.test(compact))
            || (/^(?:abc|qwerty|asdf|12345)/.test(compact) && compact.length < 13)) return 1;

    const len = Array.from(value.trim()).length;
    if (len < 8) return 2;
    if (len < 12) return 3;
    return len >= 20 && new Set(compact).size >= 9 ? 5 : 4;
}

export function initPasswordStrength() {
    for (const input of document.querySelectorAll("[data-strength-target]")) {
        const meter = document.getElementById(input.dataset.strengthTarget);
        if (!meter) continue;
        const scale = meter.querySelector("meter");
        const label = meter.querySelector("[role=status]");
        if (!scale || !label) continue;
        const update = () => {
            const score = estimatePasswordStrength(input.value);
            scale.value = score;
            const message = score === 0 ? "" : `Fortaleza estimada: ${labels[score]}. ${advice[score]}`;
            if (label.textContent !== message) label.textContent = message;
            scale.hidden = score === 0;
        };
        input.addEventListener("input", update);
        input.addEventListener("change", update);
        update();
    }
}
