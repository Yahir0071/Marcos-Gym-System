import { postJson } from "../core/api-client.js";

function initReceptionQrScanner() {
    const modal = document.getElementById("modalEscanearQr");
    const readerContainer = document.getElementById("qrReaderContainer");
    const startBtn = document.getElementById("btnStartQrCamera");
    const stopBtn = document.getElementById("btnStopQrCamera");
    const manualForm = document.getElementById("formQrManual");
    const manualInput = document.getElementById("qrCodigoManual");
    const manualBtn = document.getElementById("btnValidarQrManual");
    const resultEl = document.getElementById("qrScanResult");
    const historyEl = document.getElementById("qrScanHistory");
    const modeButtons = Array.from(modal.querySelectorAll(".qr-mode-btn"));

    if (!modal || !readerContainer || !startBtn || !stopBtn || !manualForm || !manualInput || !resultEl) {
        return;
    }

    let scanMode = "ENTRADA";
    let scanner = null;
    let cameraActive = false;
    let processing = false;
    let lastPayload = "";
    let lastScanTime = 0;

    modeButtons.forEach((btn) => {
        btn.addEventListener("click", () => {
            const nextMode = btn.dataset.scanMode === "SALIDA" ? "SALIDA" : "ENTRADA";
            if (nextMode === scanMode) return;
            scanMode = nextMode;
            lastPayload = "";
            lastScanTime = 0;
            modeButtons.forEach((candidate) => {
                const active = candidate === btn;
                candidate.classList.toggle("btn-primary", active);
                candidate.classList.toggle("active", active);
                candidate.classList.toggle("btn-outline", !active);
                candidate.setAttribute("aria-pressed", String(active));
            });
            resultEl.replaceChildren();
        });
    });

    function toggleCameraButtons(active) {
        cameraActive = active;
        startBtn.classList.toggle("d-none", active);
        stopBtn.classList.toggle("d-none", !active);
    }

    function renderMessage(title, detailLines, variant) {
        const box = document.createElement("div");
        const borderClass = variant === "success" ? "border-success text-success"
                : (variant === "info" ? "border-info text-info"
                : (variant === "danger" ? "border-danger text-danger" : "border-warning text-warning"));
        box.className = `alert bg-dark border ${borderClass} p-3 mb-0`;

        const heading = document.createElement("div");
        heading.className = "font-anton fs-6 mb-1";
        heading.textContent = title;
        box.appendChild(heading);

        detailLines.forEach((line) => {
            if (!line) return;
            const p = document.createElement("div");
            p.className = "small text-light";
            p.textContent = line;
            box.appendChild(p);
        });

        resultEl.replaceChildren(box);
    }

    function prependHistory(data, estadoTexto, statusClass) {
        if (!historyEl) return;
        const li = document.createElement("li");
        li.className = "d-flex justify-content-between align-items-center gap-2 py-1 border-bottom border-secondary";

        const left = document.createElement("span");
        left.className = "text-light text-truncate";
        const socio = data.socioNombre || "QR";
        left.textContent = `${socio} · ${estadoTexto}`;

        const right = document.createElement("span");
        right.className = `${statusClass} fw-bold text-nowrap`;
        right.textContent = data.hora || new Date().toLocaleTimeString("es-PE", { hour: "2-digit", minute: "2-digit" });

        li.append(left, right);
        historyEl.prepend(li);
        while (historyEl.childElementCount > 5) {
            historyEl.lastElementChild.remove();
        }
    }

    async function validateQrPayload(codigo) {
        const clean = (codigo || "").trim();
        if (!clean || processing) return;

        processing = true;
        if (manualBtn) manualBtn.disabled = true;
        renderMessage("Validando pase QR…", [], "warning");

        try {
            const resp = await postJson("/admin/afluencia/escanear-qr", { codigo: clean, tipo: scanMode });
            const data = await resp.json().catch(() => ({}));

            if (resp.ok && data.success === true && data.status === "CONCEDIDO") {
                const lines = [
                    data.socioNombre ? `Socio: ${data.socioNombre}${data.socioDni ? ` (DNI ${data.socioDni})` : ""}` : "",
                    data.planNombre ? `Plan: ${data.planNombre}` : "",
                    data.mensaje || "Acceso concedido."
                ];
                renderMessage("✅ ACCESO CONCEDIDO", lines, "success");
                prependHistory(data, "ENTRADA", "text-success");
                manualInput.value = "";
            } else if (resp.ok && data.success === true && data.status === "SALIDA_REGISTRADA") {
                const lines = [
                    data.socioNombre ? `Socio: ${data.socioNombre}${data.socioDni ? ` (DNI ${data.socioDni})` : ""}` : "",
                    data.mensaje || "Salida registrada."
                ];
                renderMessage("🔵 SALIDA REGISTRADA", lines, "info");
                prependHistory(data, "SALIDA", "text-info");
                manualInput.value = "";
            } else {
                const lines = [
                    data.socioNombre ? `Socio: ${data.socioNombre}` : "",
                    data.mensaje || "No se pudo validar el código QR."
                ];
                renderMessage("❌ ACCESO DENEGADO", lines, "danger");
                prependHistory(data, "DENEGADO", "text-danger");
            }
        } catch {
            renderMessage("⚠️ ERROR DE CONEXIÓN", ["No se pudo comunicar con el servidor. Inténtalo nuevamente."], "warning");
        } finally {
            processing = false;
            if (manualBtn) manualBtn.disabled = false;
        }
    }

    async function stopCamera() {
        if (!scanner || !cameraActive) {
            toggleCameraButtons(false);
            return;
        }
        try {
            await scanner.stop();
        } catch {
            // Ignora errores si la cámara ya estaba detenida.
        }
        toggleCameraButtons(false);
    }

    async function startCamera() {
        if (cameraActive) return;
        const Html5Qrcode = window.Html5Qrcode;
        if (typeof Html5Qrcode !== "function") {
            renderMessage("Cámara no disponible", [
                "No se pudo cargar el lector de cámara (sin conexión al CDN). Usa el campo de respaldo manual."
            ], "warning");
            return;
        }

        if (!scanner) {
            scanner = new Html5Qrcode("qrReaderContainer");
        }

        const onScanSuccess = (decodedText) => {
            const now = Date.now();
            if (decodedText === lastPayload && now - lastScanTime < 3000) {
                return;
            }
            lastPayload = decodedText;
            lastScanTime = now;
            validateQrPayload(decodedText);
        };

        const config = { fps: 10, qrbox: { width: 220, height: 220 } };
        try {
            await scanner.start({ facingMode: "environment" }, config, onScanSuccess, () => {});
            toggleCameraButtons(true);
        } catch {
            try {
                const cameras = await Html5Qrcode.getCameras();
                if (!cameras || cameras.length === 0) {
                    throw new Error("Sin cámaras");
                }
                await scanner.start(cameras[0].id, config, onScanSuccess, () => {});
                toggleCameraButtons(true);
            } catch {
                toggleCameraButtons(false);
                renderMessage("No se pudo abrir la cámara", [
                    "Verifica los permisos de cámara o ingresa el código manualmente abajo."
                ], "warning");
            }
        }
    }

    startBtn.addEventListener("click", startCamera);
    stopBtn.addEventListener("click", stopCamera);

    manualForm.addEventListener("submit", (event) => {
        event.preventDefault();
        validateQrPayload(manualInput.value);
    });

    modal.addEventListener("hidden.bs.modal", () => {
        stopCamera();
        lastPayload = "";
        lastScanTime = 0;
    });
}

if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initReceptionQrScanner);
} else {
    initReceptionQrScanner();
}
