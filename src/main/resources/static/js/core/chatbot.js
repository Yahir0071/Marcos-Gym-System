/**
 * core/chatbot.js - Asistente Virtual Freemium de Energy Gym
 * Renderiza estrictamente con DOM seguro (sin innerHTML) y usa CSRF vía api-client.js.
 * Soporta texto con negritas seguras (**...**), tarjetas ricas (productos con imagen, planes, promos)
 * y barras visuales de afluencia.
 */
import { getJson, postJson } from "./api-client.js";

export function initChatbot() {
    const wrapper = document.getElementById("gymChatbotWrapper");
    const toggleBtn = document.getElementById("gymChatbotToggle");
    const closeBtn = document.getElementById("gymChatbotClose");
    const panel = document.getElementById("gymChatbotPanel");
    const messagesEl = document.getElementById("gymChatbotMessages");
    const suggestionsEl = document.getElementById("gymChatbotSuggestions");
    const form = document.getElementById("gymChatbotForm");
    const input = document.getElementById("gymChatbotInput");
    const sendBtn = document.getElementById("gymChatbotSend");
    const modeBadge = document.getElementById("gymChatbotModeBadge");

    if (!wrapper || !toggleBtn || !panel || !messagesEl || !form || !input) return;

    const ruta = window.location.pathname;
    if (ruta === "/login" || ruta.startsWith("/admin") || ruta.startsWith("/tecnico")) {
        wrapper.remove();
        return;
    }

    let inicializado = false;
    let enviando = false;

    function actualizarBadge(datos) {
        if (!modeBadge) return;
        if (datos.iaDisponible) {
            const extra = typeof datos.consultasRestantesIa === "number"
                ? ` · ${datos.consultasRestantesIa} hoy`
                : "";
            modeBadge.textContent = `COACH IA ⚡${extra}`;
        } else {
            modeBadge.textContent = "ASISTENTE GYM";
        }
    }

    function esUrlInternaSegura(url) {
        return typeof url === "string" && url.startsWith("/") && !url.startsWith("//");
    }

    function esImagenSegura(url) {
        if (esUrlInternaSegura(url)) return true;
        try {
            const imagen = new URL(url);
            return ["https:", "http:"].includes(imagen.protocol) && !imagen.username && !imagen.password;
        } catch {
            return false;
        }
    }

    function renderTextoSeguro(container, texto) {
        const valor = typeof texto === "string" ? texto : "";
        const partes = valor.split(/(\*\*[^*]+\*\*)/g);
        partes.forEach((parte) => {
            if (parte.startsWith("**") && parte.endsWith("**") && parte.length > 4) {
                const strong = document.createElement("strong");
                strong.textContent = parte.slice(2, -2);
                container.appendChild(strong);
            } else if (parte) {
                container.appendChild(document.createTextNode(parte));
            }
        });
    }

    function crearTarjetaAfluencia(item) {
        const card = document.createElement("div");
        card.className = "gym-chatbot-card gym-chatbot-card-afluencia";

        const top = document.createElement("div");
        top.className = "d-flex justify-content-between align-items-center gap-2";

        const title = document.createElement("span");
        title.className = "gym-chatbot-card-title";
        title.textContent = item.titulo || "Franja";
        top.appendChild(title);

        const nivel = (item.badge || "BAJA").toUpperCase();
        const badge = document.createElement("span");
        const nivelClass = nivel === "ALTA" ? "is-alta" : (nivel === "MEDIA" ? "is-media" : "is-baja");
        badge.className = `gym-chatbot-badge ${nivelClass}`;
        badge.textContent = `${nivel} · ${item.porcentaje || "0"}%`;
        top.appendChild(badge);
        card.appendChild(top);

        const barTrack = document.createElement("div");
        barTrack.className = "gym-chatbot-bar-track";
        const barFill = document.createElement("div");
        const pctNum = Math.max(0, Math.min(100, Number(item.porcentaje) || 0));
        barFill.className = `gym-chatbot-bar-fill ${nivelClass}`;
        barFill.style.width = `${pctNum}%`;
        barTrack.appendChild(barFill);
        card.appendChild(barTrack);

        if (item.subtitulo) {
            const sub = document.createElement("div");
            sub.className = "gym-chatbot-card-sub";
            sub.textContent = item.subtitulo;
            card.appendChild(sub);
        }
        return card;
    }

    function crearTarjetaVisual(item) {
        if (!item || typeof item !== "object") return null;
        if (item.tipo === "AFLUENCIA") {
            return crearTarjetaAfluencia(item);
        }

        const card = document.createElement("div");
        card.className = "gym-chatbot-card";

        if (item.imagenUrl && esImagenSegura(item.imagenUrl)) {
            const imgWrap = document.createElement("div");
            imgWrap.className = "gym-chatbot-card-thumb";
            const img = document.createElement("img");
            img.src = item.imagenUrl;
            img.alt = item.titulo || "Producto Energy Gym";
            img.loading = "lazy";
            img.addEventListener("error", () => imgWrap.remove());
            imgWrap.appendChild(img);
            card.appendChild(imgWrap);
        }

        const info = document.createElement("div");
        info.className = "gym-chatbot-card-info";

        if (item.badge) {
            const badge = document.createElement("span");
            badge.className = "gym-chatbot-badge";
            badge.textContent = item.badge;
            info.appendChild(badge);
        }

        const title = document.createElement("div");
        title.className = "gym-chatbot-card-title";
        title.textContent = item.titulo || "";
        info.appendChild(title);

        if (item.subtitulo) {
            const sub = document.createElement("div");
            sub.className = "gym-chatbot-card-sub";
            sub.textContent = item.subtitulo;
            info.appendChild(sub);
        }

        const footer = document.createElement("div");
        footer.className = "gym-chatbot-card-footer";

        if (item.precio) {
            const price = document.createElement("span");
            price.className = "gym-chatbot-card-price";
            price.textContent = item.precio;
            footer.appendChild(price);
        }

        if (esUrlInternaSegura(item.url)) {
            const link = document.createElement("a");
            link.href = item.url;
            link.className = "gym-chatbot-card-cta";
            link.textContent = item.cta || "Ver más";
            footer.appendChild(link);
        }

        if (footer.childElementCount > 0) {
            info.appendChild(footer);
        }

        card.appendChild(info);
        return card;
    }

    function agregarIndicadorEscribiendo() {
        const bubble = document.createElement("div");
        bubble.className = "gym-chatbot-msg gym-chatbot-msg-bot gym-chatbot-typing";
        bubble.setAttribute("aria-label", "El asistente está escribiendo");
        for (let i = 0; i < 3; i++) {
            const dot = document.createElement("span");
            dot.className = "gym-chatbot-dot";
            bubble.appendChild(dot);
        }
        messagesEl.appendChild(bubble);
        messagesEl.scrollTop = messagesEl.scrollHeight;
        return bubble;
    }

    function agregarMensaje(texto, remitente, enlaces = [], tarjetas = []) {
        const bubble = document.createElement("div");
        bubble.className = `gym-chatbot-msg gym-chatbot-msg-${remitente}`;

        const body = document.createElement("div");
        body.className = "gym-chatbot-msg-text";
        if (remitente === "bot") {
            renderTextoSeguro(body, texto);
        } else {
            body.textContent = texto;
        }
        bubble.appendChild(body);

        if (Array.isArray(tarjetas) && tarjetas.length > 0) {
            const cardsWrap = document.createElement("div");
            cardsWrap.className = "gym-chatbot-cards";
            tarjetas.forEach((item) => {
                const cardEl = crearTarjetaVisual(item);
                if (cardEl) cardsWrap.appendChild(cardEl);
            });
            if (cardsWrap.childElementCount > 0) {
                bubble.appendChild(cardsWrap);
            }
        }

        if (Array.isArray(enlaces) && enlaces.length > 0) {
            const linksWrap = document.createElement("div");
            linksWrap.className = "gym-chatbot-links mt-2 d-flex flex-wrap gap-1";
            enlaces.forEach((item) => {
                if (!item || !esUrlInternaSegura(item.url)) return;
                const a = document.createElement("a");
                a.href = item.url;
                a.className = "btn btn-outline btn-sm py-0 px-2 text-2xs";
                a.textContent = item.texto || "Ver más";
                linksWrap.appendChild(a);
            });
            if (linksWrap.childElementCount > 0) {
                bubble.appendChild(linksWrap);
            }
        }

        messagesEl.appendChild(bubble);
        messagesEl.scrollTop = messagesEl.scrollHeight;
        return bubble;
    }

    function renderSugerencias(sugerencias) {
        if (!suggestionsEl) return;
        suggestionsEl.replaceChildren();
        if (!Array.isArray(sugerencias)) return;
        sugerencias.slice(0, 4).forEach((texto) => {
            const btn = document.createElement("button");
            btn.type = "button";
            btn.className = "gym-chatbot-chip";
            btn.textContent = texto;
            btn.addEventListener("click", () => enviarConsulta(texto));
            suggestionsEl.appendChild(btn);
        });
    }

    async function cargarBienvenida() {
        if (inicializado) return;
        inicializado = true;
        const cargando = agregarIndicadorEscribiendo();
        try {
            const resp = await getJson("/api/chatbot/bienvenida");
            const datos = await resp.json().catch(() => ({}));
            cargando.remove();
            if (resp.ok && datos.success) {
                actualizarBadge(datos);
                agregarMensaje(datos.respuesta, "bot", datos.enlaces, datos.tarjetas);
                renderSugerencias(datos.sugerencias);
            } else {
                agregarMensaje("¡Hola! Pregúntame sobre planes, horarios, afluencia o suplementos.", "bot");
            }
        } catch {
            cargando.remove();
            agregarMensaje("No se pudo iniciar el asistente en este momento.", "bot");
        }
    }

    async function enviarConsulta(textoRaw) {
        const texto = (textoRaw || "").trim();
        if (!texto || enviando) return;
        enviando = true;
        input.value = "";
        input.disabled = true;
        if (sendBtn) sendBtn.disabled = true;

        agregarMensaje(texto, "user");
        const escribiendo = agregarIndicadorEscribiendo();

        try {
            const resp = await postJson("/api/chatbot/mensaje", { mensaje: texto });
            const datos = await resp.json().catch(() => ({}));
            escribiendo.remove();
            if (resp.ok && datos.success && datos.respuesta) {
                actualizarBadge(datos);
                agregarMensaje(datos.respuesta, "bot", datos.enlaces, datos.tarjetas);
                renderSugerencias(datos.sugerencias);
            } else {
                agregarMensaje(datos.mensaje || "No pude procesar tu consulta. Inténtalo de nuevo.", "bot");
            }
        } catch {
            escribiendo.remove();
            agregarMensaje("Error de conexión. Inténtalo nuevamente.", "bot");
        } finally {
            enviando = false;
            input.disabled = false;
            if (sendBtn) sendBtn.disabled = false;
            input.focus();
        }
    }

    panel.classList.add("d-none");
    toggleBtn.setAttribute("aria-expanded", "false");

    function alternarPanel(abrir) {
        const mostrar = typeof abrir === "boolean" ? abrir : panel.classList.contains("d-none");
        panel.classList.toggle("d-none", !mostrar);
        toggleBtn.setAttribute("aria-expanded", String(mostrar));
        if (mostrar) {
            cargarBienvenida();
            if (window.innerWidth > 768) {
                setTimeout(() => input.focus(), 50);
            }
        }
    }

    toggleBtn.addEventListener("click", () => alternarPanel());
    closeBtn?.addEventListener("click", () => alternarPanel(false));
    form.addEventListener("submit", (e) => {
        e.preventDefault();
        enviarConsulta(input.value);
    });
}
