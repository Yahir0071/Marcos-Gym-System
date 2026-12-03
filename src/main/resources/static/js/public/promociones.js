/**
 * public/promociones.js - Energy Gym Promotions & Coupons (DOM Seguro - C04)
 * Responsabilidad: Cuenta regresiva real al cierre de mes, filtros, copia en 1 clic y modal de detalle.
 */

import { openSafeGymModal, createDomElement, createIcon } from "../core/modal.js";
import { showGymToast } from "../core/toast.js";

function copyCodeWithFeedback(button, code) {
    if (navigator.clipboard) {
        navigator.clipboard.writeText(code).catch(() => {});
    }
    const originalNodes = Array.from(button.childNodes).map(n => n.cloneNode(true));
    button.replaceChildren(createIcon("fa-solid fa-check me-1"), document.createTextNode("¡COPIADO!"));
    showGymToast(`Código ${code} copiado al portapapeles`, "fa-ticket");
    setTimeout(() => {
        if (button.isConnected) {
            button.replaceChildren(...originalNodes);
        }
    }, 2000);
}

export function initPromoCountdown() {
    const daysEl = document.getElementById("promoCdDays");
    const hoursEl = document.getElementById("promoCdHours");
    const minsEl = document.getElementById("promoCdMins");
    const secsEl = document.getElementById("promoCdSecs");
    if (!daysEl || !hoursEl || !minsEl || !secsEl) return;

    const now = new Date();
    const endOfMonth = new Date(now.getFullYear(), now.getMonth() + 1, 0, 23, 59, 59);
    const update = () => {
        const diffSec = Math.max(0, Math.floor((endOfMonth.getTime() - Date.now()) / 1000));
        const d = Math.floor(diffSec / 86400);
        const h = Math.floor((diffSec % 86400) / 3600);
        const m = Math.floor((diffSec % 3600) / 60);
        const s = diffSec % 60;
        daysEl.textContent = String(d).padStart(2, "0");
        hoursEl.textContent = String(h).padStart(2, "0");
        minsEl.textContent = String(m).padStart(2, "0");
        secsEl.textContent = String(s).padStart(2, "0");
    };
    update();
    setInterval(update, 1000);
}

export function initPromoCoupons() {
    // Copia directa en 1 clic
    document.querySelectorAll(".btn-copy-coupon").forEach((btn) => {
        btn.addEventListener("click", function () {
            const code = this.getAttribute("data-code");
            if (code) copyCodeWithFeedback(this, code);
        });
    });

    // Filtros rápidos por categoría de cupón
    const filterBtns = document.querySelectorAll(".promo-filter-btn");
    const couponCards = document.querySelectorAll("#couponsGrid .coupon-ticket");
    if (filterBtns.length > 0 && couponCards.length > 0) {
        filterBtns.forEach((btn) => {
            btn.addEventListener("click", function () {
                const cat = this.getAttribute("data-promo-cat") || "ALL";
                filterBtns.forEach((b) => {
                    b.classList.remove("btn-primary", "active");
                    b.classList.add("btn-outline");
                });
                this.classList.remove("btn-outline");
                this.classList.add("btn-primary", "active");
                couponCards.forEach((card) => {
                    const cardCat = card.getAttribute("data-promo-cat") || "";
                    card.classList.toggle("d-none", cat !== "ALL" && cardCat !== cat);
                });
            });
        });
    }

    // Modal de detalle y condiciones
    const promoBtns = document.querySelectorAll(".btn-promo-detail");
    if (promoBtns.length === 0) return;

    promoBtns.forEach((btn) => {
        btn.addEventListener("click", function () {
            const title = this.getAttribute("data-promo-title") || "PROMOCIÓN EXCLUSIVA";
            const code = this.getAttribute("data-promo-code") || "ENERGY2X1";
            const desc = this.getAttribute("data-promo-desc") || "Descuento en planes y productos.";
            const ctaUrl = this.getAttribute("data-promo-cta") || "/planes";
            const ctaLabel = this.getAttribute("data-promo-cta-label") || "IR A PLANES";

            const body = createDomElement("div");
            body.appendChild(createDomElement("p", "text-light text-sm mb-4", desc));

            const codeCard = createDomElement(
                "div",
                "p-3 rounded bg-elevated border border-secondary d-flex justify-content-between align-items-center flex-wrap gap-2 mb-4"
            );
            const codeInfo = createDomElement("div");
            codeInfo.append(
                createDomElement("small", "text-muted text-2xs fw-bold d-block", "CÓDIGO PROMOCIONAL"),
                createDomElement("span", "font-anton fs-4 text-primary tracking-wider", code)
            );

            const copyBtn = createDomElement("button", "btn btn-primary py-2 px-3 text-xs");
            copyBtn.type = "button";
            copyBtn.id = "btnCopyPromoCode";
            copyBtn.append(createIcon("fa-regular fa-copy me-1"), document.createTextNode("COPIAR CÓDIGO"));
            copyBtn.addEventListener("click", () => copyCodeWithFeedback(copyBtn, code));

            codeCard.append(codeInfo, copyBtn);

            const actions = createDomElement("div", "d-flex flex-wrap gap-2");
            const ctaLink = createDomElement("a", "btn btn-primary flex-grow-1", ctaLabel);
            ctaLink.href = ctaUrl.startsWith("/") && !ctaUrl.startsWith("//") ? ctaUrl : "/planes";
            const closeBtn = createDomElement("button", "btn btn-outline flex-grow-1", "CERRAR");
            closeBtn.type = "button";
            closeBtn.setAttribute("data-bs-dismiss", "modal");
            actions.append(ctaLink, closeBtn);

            body.append(codeCard, actions);

            openSafeGymModal(title, body, "fa-solid fa-ticket text-primary me-2");
        });
    });
}
