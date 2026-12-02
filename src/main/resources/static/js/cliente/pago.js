/**
 * cliente/pago.js - Pasarela de pago interactiva (entorno académico, sin cobros reales).
 * Valida campos bancarios/Yape únicamente en el cliente y nunca envía PAN/CVV al servidor.
 * Solo navega a "Compra exitosa" cuando el servidor confirma que el pedido se guardó.
 */
import { postJson } from "../core/api-client.js";
import { showGymToast } from "../core/toast.js";

const nuevaReferencia = () =>
    (window.crypto && crypto.randomUUID)
        ? crypto.randomUUID()
        : `${Date.now()}-${Math.random().toString(16).slice(2)}`;

export function initPasarelaSimulada({ getStoredCartItems, onCartOrdered }) {
    let referenciaPendiente = null;   // se reutiliza SOLO si no hubo respuesta del servidor (error de red)
    let procesando = false;
    let metodoActivo = "TARJETA";
    const checkoutError = document.getElementById("checkoutError");

    const informarError = (mensaje) => {
        if (checkoutError) checkoutError.textContent = mensaje;
        else showGymToast(mensaje, "fa-circle-exclamation", "error");
    };

    const bloquear = (btn, valor) => {
        procesando = valor;
        if (btn instanceof HTMLButtonElement) btn.disabled = valor;
        btn.classList.toggle("disabled", valor);
        btn.setAttribute("aria-disabled", String(valor));
    };

    // ---- 0) UI interactiva de métodos de pago (Tarjeta, Yape/Plin, Recepción)
    const tabs = Array.from(document.querySelectorAll(".gym-pay-tab"));
    const panelTarjeta = document.getElementById("panelPayTarjeta");
    const panelYape = document.getElementById("panelPayYape");
    const panelRecepcion = document.getElementById("panelPayRecepcion");
    const primaryBtn = document.getElementById("btnPrimaryCheckout");

    const cardHolder = document.getElementById("payCardHolder");
    const cardNumber = document.getElementById("payCardNumber");
    const cardExpiry = document.getElementById("payCardExpiry");
    const cardCvv = document.getElementById("payCardCvv");
    const yapeCode = document.getElementById("payYapeCode");

    const previewBrand = document.getElementById("cardPreviewBrand");
    const previewNumber = document.getElementById("cardPreviewNumber");
    const previewHolder = document.getElementById("cardPreviewHolder");
    const previewExpiry = document.getElementById("cardPreviewExpiry");

    function actualizarPreviewTarjeta() {
        if (!cardNumber || !cardHolder || !cardExpiry) return;
        const digits = cardNumber.value.replace(/\D/g, "").slice(0, 16);
        cardNumber.value = digits.replace(/(.{4})/g, "$1 ").trim();

        if (previewNumber) {
            previewNumber.textContent = digits.length > 0
                ? cardNumber.value.padEnd(19, "•")
                : "•••• •••• •••• 4242";
        }
        if (previewBrand) {
            previewBrand.textContent = digits.startsWith("5") ? "MASTERCARD"
                : (digits.startsWith("4") ? "VISA" : "TARJETA");
        }
        if (previewHolder) {
            const nombre = cardHolder.value.trim().toUpperCase();
            previewHolder.textContent = nombre || "TITULAR DE LA TARJETA";
        }

        const expDigits = cardExpiry.value.replace(/\D/g, "").slice(0, 4);
        cardExpiry.value = expDigits.length > 2
            ? `${expDigits.slice(0, 2)}/${expDigits.slice(2)}`
            : expDigits;
        if (previewExpiry) {
            previewExpiry.textContent = cardExpiry.value || "MM/AA";
        }
    }

    async function renderYapeQr() {
        const img = document.getElementById("yapeQrImg");
        const label = document.getElementById("yapeAmountLabel");
        const total = document.getElementById("checkoutSummaryTotal")?.textContent || "S/ 0.00";
        if (label) label.textContent = `Monto a transferir: ${total}`;
        if (!img) return;
        try {
            const { qrcode } = await import("../vendor/qrcode-generator.js");
            const qr = qrcode(0, "M");
            qr.addData(`ENERGY GYM YAPE 987654321 ${total}`, "Byte");
            qr.make();
            img.src = qr.createDataURL(5, 8);
            img.hidden = false;
        } catch {
            img.hidden = true;
        }
    }

    function seleccionarMetodo(metodo) {
        metodoActivo = metodo;
        if (checkoutError) checkoutError.textContent = "";
        tabs.forEach((tab) => {
            const active = tab.dataset.payMethod === metodo;
            tab.classList.toggle("active", active);
            tab.setAttribute("aria-selected", String(active));
        });
        panelTarjeta?.classList.toggle("d-none", metodo !== "TARJETA");
        panelYape?.classList.toggle("d-none", metodo !== "YAPE_PLIN");
        panelRecepcion?.classList.toggle("d-none", metodo !== "RECEPCION");

        if (primaryBtn) {
            if (metodo === "RECEPCION") {
                primaryBtn.dataset.gatewayScenario = "EN_PROCESO";
                primaryBtn.textContent = "RESERVAR PARA PAGAR EN RECEPCIÓN";
            } else {
                primaryBtn.dataset.gatewayScenario = "PAGADO";
                primaryBtn.textContent = "CONFIRMAR Y PAGAR";
            }
        }
        if (metodo === "YAPE_PLIN") {
            renderYapeQr();
        }
    }

    tabs.forEach((tab) => {
        tab.addEventListener("click", () => seleccionarMetodo(tab.dataset.payMethod || "TARJETA"));
    });

    cardHolder?.addEventListener("input", actualizarPreviewTarjeta);
    cardNumber?.addEventListener("input", actualizarPreviewTarjeta);
    cardExpiry?.addEventListener("input", actualizarPreviewTarjeta);
    cardCvv?.addEventListener("input", () => {
        cardCvv.value = cardCvv.value.replace(/\D/g, "").slice(0, 4);
    });
    yapeCode?.addEventListener("input", () => {
        yapeCode.value = yapeCode.value.replace(/\D/g, "").slice(0, 6);
    });

    document.getElementById("btnFillDemoCard")?.addEventListener("click", () => {
        if (cardHolder) cardHolder.value = "CARLOS MENDOZA";
        if (cardNumber) cardNumber.value = "4242 4242 4242 4242";
        if (cardExpiry) cardExpiry.value = "12/29";
        if (cardCvv) cardCvv.value = "123";
        if (checkoutError) checkoutError.textContent = "";
        actualizarPreviewTarjeta();
    });

    document.getElementById("btnFillDemoYape")?.addEventListener("click", () => {
        if (yapeCode) yapeCode.value = "482910";
        if (checkoutError) checkoutError.textContent = "";
    });

    function validarCamposMetodoPago(scenario, esBotonPrincipal) {
        if (!esBotonPrincipal || scenario !== "PAGADO") return true;
        if (metodoActivo === "TARJETA") {
            const digits = (cardNumber?.value || "").replace(/\D/g, "");
            const expiry = (cardExpiry?.value || "").trim();
            const cvv = (cardCvv?.value || "").replace(/\D/g, "");
            const holder = (cardHolder?.value || "").trim();
            if (!holder || digits.length !== 16 || !/^(0[1-9]|1[0-2])\/\d{2}$/.test(expiry) || cvv.length < 3) {
                informarError("Completa los datos de tu tarjeta o pulsa 'Autocompletar tarjeta de prueba'.");
                return false;
            }
        } else if (metodoActivo === "YAPE_PLIN") {
            const code = (yapeCode?.value || "").replace(/\D/g, "");
            if (code.length !== 6) {
                informarError("Ingresa el código de aprobación de 6 dígitos de Yape/Plin o usa el código de prueba.");
                return false;
            }
        }
        return true;
    }

    // ---- 1) Botones de escenario: PAGADO / EN_PROCESO / RECHAZADO / CANCELADO
    document.querySelectorAll(".btn-process-gateway").forEach((btn) => {
        btn.addEventListener("click", async (e) => {
            e.preventDefault();
            if (procesando) return;

            const scenario = btn.dataset.gatewayScenario || "PAGADO";
            if (!validarCamposMetodoPago(scenario, btn === primaryBtn)) {
                return;
            }

            const reservationCheckout = document.getElementById("reservationCheckout");
            const planCheckout = document.getElementById("planCheckout");
            const payload = {
                referencia: referenciaPendiente ?? nuevaReferencia(),
                estado: scenario
            };
            if (planCheckout) {
                payload.tipoConcepto = "MEMBRESIA";
                payload.planId = Number(planCheckout.dataset.planId);
                payload.periodo = planCheckout.dataset.periodo;
            } else if (reservationCheckout) {
                payload.reservaId = Number(reservationCheckout.dataset.reservationId);
            } else {
                payload.items = getStoredCartItems().map(({ id, qty }) => ({ id, qty }));
                if (!payload.items.length) {
                    informarError("Tu carrito está vacío.");
                    return;
                }
            }

            if (checkoutError) checkoutError.textContent = "";
            bloquear(btn, true);
            try {
                const resp = await postJson("/cliente/api/compras", payload);
                const data = await resp.json().catch(() => ({}));
                referenciaPendiente = (resp.status >= 500 || (resp.ok && !data.codigo)) ? payload.referencia : null;

                if (resp.status === 401 || resp.redirected) {
                    window.location.href = "/login";
                    return;
                }
                if (!resp.ok || !data.success || !data.codigo) {
                    const detalle = data.errores ? Object.values(data.errores)[0] : null;
                    informarError(detalle || data.mensaje || "No se pudo procesar la operación. Puedes reintentarlo.");
                    bloquear(btn, false);
                    return;                                     // NO navega y NO borra el carrito
                }

                const rutas = {PAGADO: "/cliente/compra-exitosa", EN_PROCESO: "/cliente/pago-en-proceso",
                    RECHAZADO: "/cliente/pago-rechazado", CANCELADO: "/cliente/pago-cancelado"};
                if (!Object.hasOwn(rutas, data.estadoPago)) {
                    referenciaPendiente = payload.referencia;
                    informarError("No se pudo confirmar el resultado. Puedes reintentarlo.");
                    bloquear(btn, false);
                    return;
                }
                if (!reservationCheckout && !planCheckout &&
                    (data.estadoPago === "PAGADO" || data.estadoPago === "EN_PROCESO")) {
                    onCartOrdered();
                }
                window.location.href = `${rutas[data.estadoPago]}?codigo=${encodeURIComponent(data.codigo)}`;
            } catch (err) {
                referenciaPendiente = payload.referencia;       // reintento seguro: el servidor detecta el duplicado
                informarError("Error de conexión. Puedes reintentar sin duplicar la operación.");
                bloquear(btn, false);
            }
        });
    });

    // ---- 2) Aprobar o cancelar una operación pendiente
    const resolverPendiente = (selector, endpoint, mensajeError) => {
        const btn = document.querySelector(selector);
        if (!btn) return;
        btn.addEventListener("click", async (e) => {
            e.preventDefault();
            if (procesando) return;

            const codigo = btn.getAttribute("data-codigo");
            const targetHref = btn.getAttribute("href");
            bloquear(btn, true);
            try {
                const resp = await postJson(`${endpoint}?codigo=${encodeURIComponent(codigo)}`, {});
                const data = await resp.json().catch(() => ({}));
                if (!resp.ok || !data.success) {
                    showGymToast(data.mensaje || mensajeError, "fa-triangle-exclamation");
                    bloquear(btn, false);
                    return;
                }
                window.location.href = targetHref;
            } catch (err) {
                showGymToast("Error de red. Intenta nuevamente.", "fa-wifi");
                bloquear(btn, false);
            }
        });
    };
    resolverPendiente("#btnApprovePendingOrder", "/cliente/api/compras/aprobar", "No se pudo aprobar la operación.");
    resolverPendiente("#btnCancelPendingOrder", "/cliente/api/compras/cancelar", "No se pudo cancelar la operación.");
}
