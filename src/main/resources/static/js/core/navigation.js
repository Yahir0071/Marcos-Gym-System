/**
 * core/navigation.js - Energy Gym Layout & Navigation Engine
 * Responsabilidad: Manejo de barra de navegación, reloj en vivo, sidebars responsivos y pase QR.
 */

import { getCsrfHeaders } from "./api-client.js";

export function initNavbar() {
    const navbar = document.querySelector(".navbar-main");
    if (navbar) {
        window.addEventListener("scroll", () => {
            if (window.scrollY > 30) navbar.classList.add("scrolled");
            else navbar.classList.remove("scrolled");
        });

        const currentPath = window.location.pathname;
        document.querySelectorAll(".navbar-main .nav-link").forEach((link) => {
            const href = link.getAttribute("href");
            if (href && currentPath.includes(href) && href !== "/") {
                document.querySelectorAll(".navbar-main .nav-link").forEach((l) => l.classList.remove("active"));
                link.classList.add("active");
            }
        });
    }
}

export function initLiveClock() {
    const liveClock = document.getElementById("liveClock");
    if (liveClock) {
        const updateClock = () => {
            const now = new Date();
            liveClock.textContent = now.toLocaleTimeString("es-PE", { hour: "2-digit", minute: "2-digit", second: "2-digit" });
        };
        updateClock();
        setInterval(updateClock, 1000);
    }
}

export function initSidebars() {
    const bindSidebar = (openBtnId, closeBtnId, sidebarId) => {
        const openBtn = document.getElementById(openBtnId);
        const closeBtn = document.getElementById(closeBtnId);
        const sidebar = document.getElementById(sidebarId);
        if (!sidebar) return;

        const openSidebar = () => {
            sidebar.classList.add("show");
            if (openBtn) openBtn.setAttribute("aria-expanded", "true");
            if (closeBtn) {
                closeBtn.focus();
            } else {
                const firstLink = sidebar.querySelector("a, button");
                if (firstLink) firstLink.focus();
            }
        };

        const closeSidebar = (returnFocus = false) => {
            if (!sidebar.classList.contains("show")) return;
            sidebar.classList.remove("show");
            if (openBtn) {
                openBtn.setAttribute("aria-expanded", "false");
                if (returnFocus) openBtn.focus();
            }
        };

        if (openBtn) {
            openBtn.setAttribute("aria-controls", sidebarId);
            openBtn.setAttribute("aria-expanded", "false");
            openBtn.addEventListener("click", openSidebar);
        }
        if (closeBtn) {
            closeBtn.addEventListener("click", () => closeSidebar(true));
        }

        document.addEventListener("keydown", (ev) => {
            if (ev.key === "Escape" && sidebar.classList.contains("show")) {
                closeSidebar(true);
            }
        });

        document.addEventListener("click", (ev) => {
            if (!sidebar.classList.contains("show")) return;
            const target = ev.target;
            if (target instanceof Node && !sidebar.contains(target) && (!openBtn || !openBtn.contains(target))) {
                closeSidebar(false);
            }
        });
    };
    bindSidebar("openSidebarBtn", "closeSidebarBtn", "adminSidebar");
    bindSidebar("openClientSidebarBtn", "closeClientSidebarBtn", "clientSidebar");
}

export function initQrPass() {
    const carnet = document.getElementById("carnetDigital");
    if (!carnet) return;

    const imagen = document.getElementById("carnetCodigo");
    const codigoTexto = document.getElementById("carnetCodigoTexto");
    const vigencia = document.getElementById("carnetVigencia");
    const regenerar = document.getElementById("carnetRegenerar");
    const resultado = document.getElementById("carnetResultado");
    let temporizador;
    let cargando = false;

    function informar(texto, tipo) {
        resultado.textContent = texto;
        resultado.className = "small mb-0" + (tipo ? " text-" + tipo : "");
    }

    function limpiarTemporizador() {
        if (temporizador) {
            clearInterval(temporizador);
            temporizador = undefined;
        }
    }

    function iniciarCuentaRegresiva(segundosTotales) {
        limpiarTemporizador();
        let restantes = Math.max(0, Number(segundosTotales) || 300);

        const actualizarTexto = () => {
            if (!vigencia) return;
            if (restantes <= 0) {
                vigencia.textContent = "Código expirado. Pulsa Regenerar QR.";
                vigencia.className = "small text-warning mb-0";
                limpiarTemporizador();
                return;
            }
            const min = String(Math.floor(restantes / 60)).padStart(2, "0");
            const seg = String(restantes % 60).padStart(2, "0");
            vigencia.textContent = `Válido por ${min}:${seg}`;
            vigencia.className = "small text-muted mb-0";
        };

        actualizarTexto();
        if (restantes > 0) {
            temporizador = setInterval(() => {
                restantes -= 1;
                actualizarTexto();
            }, 1000);
        }
    }

    async function cargarQr() {
        if (cargando) return;
        cargando = true;
        limpiarTemporizador();
        if (regenerar) regenerar.disabled = true;
        imagen.hidden = true;
        imagen.removeAttribute("src");
        if (codigoTexto) codigoTexto.textContent = "";
        if (vigencia) {
            vigencia.textContent = "Generando código QR…";
            vigencia.className = "small text-muted mb-0";
        }
        delete carnet.dataset.qrToken;
        informar("", "");
        try {
            const [{ qrcode }, resp] = await Promise.all([
                import("../vendor/qrcode-generator.js"),
                fetch(carnet.dataset.qrUrl || "/cliente/api/carnet/qr", { headers: getCsrfHeaders(false) })
            ]);
            if (!carnet.open) return;
            const datos = await resp.json().catch(() => ({}));
            if (!resp.ok || !datos.success || !datos.contenidoQr) {
                throw new Error(datos.mensaje || "QR no disponible");
            }
            carnet.dataset.qrToken = datos.token || "";
            const codigo = qrcode(0, "M");
            codigo.addData(datos.contenidoQr, "Alphanumeric");
            codigo.make();
            imagen.src = codigo.createDataURL(6, 24);
            imagen.hidden = false;
            if (codigoTexto) codigoTexto.textContent = datos.token || "";
            iniciarCuentaRegresiva(datos.expiraEnSegundos || 300);
        } catch {
            if (vigencia) vigencia.textContent = "";
            informar("No se pudo generar el código del carnet. Pulsa Regenerar QR o cierra y vuelve a abrir esta ventana.", "warning");
        } finally {
            cargando = false;
            if (regenerar) regenerar.disabled = false;
        }
    }

    function abrir() {
        if (carnet.open) return;
        carnet.showModal();
        cargarQr();
    }

    regenerar?.addEventListener("click", cargarQr);
    carnet.addEventListener("close", () => {
        limpiarTemporizador();
        if (regenerar) regenerar.disabled = false;
    });
    document.querySelectorAll("#btnTopbarQr, #btnOpenQrPass, [data-open-qr-pass], .btn-open-qr-pass")
        .forEach(boton => boton.addEventListener("click", abrir));
}
