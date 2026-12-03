import { createDomElement } from "../core/modal.js";
import { showGymToast } from "../core/toast.js";
import { initPasarelaSimulada } from "./pago.js";

export { initWorkoutTracker } from "./rutina.js";

const cartKey = "energyGymCartItems";
const MAX_ITEM_QTY = 99;
const soles = (amount) => `S/ ${Number(amount).toFixed(2)}`;

function parseStock(value) {
    if (value === undefined || value === null || value === "") return null;
    const num = Number(value);
    return Number.isSafeInteger(num) && num >= 0 ? num : null;
}

function loadCart() {
    try {
        const stored = JSON.parse(sessionStorage.getItem(cartKey) || "[]");
        if (!Array.isArray(stored) || sessionStorage.getItem("energyGymCartPaid") === "true") return [];
        return stored.map(item => itemFromData(item, item?.qty)).filter(Boolean);
    } catch {
        return [];
    }
}

function itemFromData(data, quantity) {
    const id = Number(data?.id);
    const price = Number(data?.price);
    const qty = Number(quantity);
    if (!Number.isSafeInteger(id) || id < 1 || !Number.isFinite(price) || price < 0 ||
        !Number.isSafeInteger(qty) || qty < 1 || typeof data.name !== "string") return null;
    const stock = parseStock(data?.stock);
    const maxAllowed = stock !== null ? Math.min(stock, MAX_ITEM_QTY) : MAX_ITEM_QTY;
    if (maxAllowed < 1) return null;
    return {
        id,
        name: data.name,
        category: String(data.category || "Otros"),
        img: String(data.img || ""),
        price,
        qty: Math.min(qty, maxAllowed),
        stock
    };
}

function resolveButtonStock(btn) {
    const direct = parseStock(btn?.dataset?.stock);
    if (direct !== null) return direct;
    const cardBadge = btn?.closest(".product-item-card")?.querySelector(".product-stock-badge");
    if (cardBadge) return parseStock(cardBadge.getAttribute("data-stock"));
    const detailStock = document.getElementById("detailStockCount");
    if (detailStock) return parseStock(detailStock.textContent?.trim());
    return null;
}

function productPhoto(item, width) {
    const box = createDomElement("div", "product-cart-thumb d-flex align-items-center justify-content-center rounded border border-secondary p-1 flex-shrink-0");
    box.style.width = width;
    box.style.height = width;
    if (!item.img) return box;
    try {
        const url = new URL(item.img, window.location.origin);
        if (!["http:", "https:"].includes(url.protocol)) return box;
        const img = createDomElement("img", "img-fluid h-100 obj-contain");
        img.src = url.href;
        img.alt = item.name;
        box.append(img);
    } catch {
        // El catálogo puede contener productos sin imagen válida.
    }
    return box;
}

function cartRow(item, render) {
    const maxAllowed = item.stock !== null && item.stock !== undefined
        ? Math.min(item.stock, MAX_ITEM_QTY)
        : MAX_ITEM_QTY;
    const row = createDomElement("article", "cart-item-row d-flex align-items-center justify-content-between flex-wrap gap-3 p-3 border-bottom border-secondary");
    const product = createDomElement("div", "d-flex align-items-center gap-3");
    const details = createDomElement("div");
    details.append(
        createDomElement("p", "font-anton text-primary text-xs mb-1", item.category),
        createDomElement("h2", "font-anton text-light fs-5 mb-1", item.name),
        createDomElement("p", "text-muted text-xs mb-0", `Precio unitario ${soles(item.price)}`)
    );
    if (typeof item.stock === "number") {
        details.append(createDomElement("p", "text-2xs text-muted mb-0 mt-1", `Stock disponible: ${item.stock} uds`));
    }
    product.append(productPhoto(item, "64px"), details);

    const quantity = createDomElement("div", "d-flex align-items-center gap-2");
    const minus = createDomElement("button", "btn btn-outline px-3", "−");
    const plus = createDomElement("button", "btn btn-outline px-3", "+");
    const remove = createDomElement("button", "btn btn-link text-danger px-0", "Eliminar");
    for (const button of [minus, plus, remove]) button.type = "button";
    minus.setAttribute("aria-label", `Disminuir cantidad de ${item.name}`);
    plus.setAttribute("aria-label", `Aumentar cantidad de ${item.name}`);
    remove.setAttribute("aria-label", `Eliminar ${item.name}`);
    minus.disabled = item.qty <= 1;
    plus.disabled = item.qty >= maxAllowed;
    if (plus.disabled && typeof item.stock === "number") {
        plus.title = `Máximo disponible: ${maxAllowed} unidad(es)`;
    }
    minus.onclick = () => render(item.id, item.qty - 1, 0);
    plus.onclick = () => {
        if (item.qty >= maxAllowed) {
            showGymToast(`Solo hay ${maxAllowed} unidad(es) disponibles de ${item.name}.`, "fa-circle-exclamation", "error");
            return;
        }
        render(item.id, item.qty + 1, 1);
    };
    remove.onclick = () => render(item.id, 0, 2);
    quantity.append(minus, createDomElement("span", "text-light fw-bold px-2", String(item.qty)), plus);

    const actions = createDomElement("div", "text-end ms-auto");
    actions.append(createDomElement("strong", "text-primary font-anton d-block", soles(item.qty * item.price)), remove);
    row.append(product, quantity, actions);
    return row;
}

function checkoutItems(cart) {
    const reservation = document.getElementById("reservationCheckout");
    if (reservation) {
        const item = itemFromData({ ...reservation.dataset, id: reservation.dataset.productId }, reservation.dataset.qty);
        return item ? [item] : [];
    }
    const plan = document.getElementById("planCheckout");
    if (plan) return [{ name: plan.dataset.name, category: "Membresía", img: "", price: Number(plan.dataset.price), qty: 1 }];
    return cart;
}

function renderCheckout(items) {
    const list = document.getElementById("checkoutItemsList");
    if (!list) return;
    if (!items.length) {
        const message = createDomElement("p", "text-muted mb-2", "Tu carrito está vacío.");
        const link = createDomElement("a", "btn btn-outline", "Volver al catálogo");
        link.href = "/cliente/productos";
        list.replaceChildren(message, link);
        const totalRow = document.getElementById("checkoutTotalRow");
        if (totalRow) {
            totalRow.classList.add("d-none");
            totalRow.classList.remove("d-flex");
        }
        const actions = document.getElementById("checkoutActions");
        if (actions) actions.hidden = true;
        return;
    }
    const lines = items.map(item => {
        const line = createDomElement("div", "d-flex align-items-center justify-content-between gap-3 mb-2");
        const info = createDomElement("div", "d-flex align-items-center gap-2");
        const details = createDomElement("div");
        details.append(createDomElement("div", "text-light", `${item.qty} × ${item.name}`),
            createDomElement("span", "text-muted text-xs", item.category));
        if (item.img) info.append(productPhoto(item, "44px"));
        info.append(details);
        line.append(info, createDomElement("strong", "text-light text-nowrap", soles(item.qty * item.price)));
        return line;
    });
    list.replaceChildren(...lines);
    document.getElementById("checkoutSummaryTotal").textContent = soles(items.reduce((total, item) => total + item.price * item.qty, 0));
    const totalRow = document.getElementById("checkoutTotalRow");
    totalRow.classList.remove("d-none");
    totalRow.classList.add("d-flex");
    document.getElementById("checkoutActions").hidden = false;
}

export function initCartAndCompras() {
    let cart = loadCart();
    const cartList = document.getElementById("cartItemsContainer");
    const cartBadge = document.getElementById("headerCartBadge");

    const syncAddButtons = () => {
        document.querySelectorAll(".btn-quick-add-cart").forEach(btn => {
            const id = Number(btn.dataset.id);
            const stock = resolveButtonStock(btn);
            if (stock === null) return;
            const maxAllowed = Math.min(stock, MAX_ITEM_QTY);
            const inCart = cart.find(p => p.id === id)?.qty || 0;
            const atLimit = maxAllowed <= 0 || inCart >= maxAllowed;
            btn.disabled = atLimit;
            if (maxAllowed <= 0) {
                btn.title = "Producto agotado";
            } else if (inCart >= maxAllowed) {
                btn.title = `Ya tienes las ${maxAllowed} unidad(es) disponibles en tu carrito`;
            } else {
                btn.title = "Agregar al carrito";
            }
        });
    };

    const saveCart = () => {
        if (cartBadge) cartBadge.textContent = String(cart.reduce((sum, item) => sum + item.qty, 0));
        try {
            sessionStorage.setItem(cartKey, JSON.stringify(cart));
            sessionStorage.removeItem("energyGymCartPaid");
            sessionStorage.removeItem("energyGymCartTotal");
            sessionStorage.removeItem("energyGymBuyerInfo");
        } catch {
            // Mantener operativa la vista actual aunque el navegador bloquee el almacenamiento.
        }
        syncAddButtons();
    };

    const renderCart = (focusId, focusIndex) => {
        if (!cartList) return;
        const changeQuantity = (id, qty, index) => {
            if (qty <= 0) {
                cart = cart.filter(item => item.id !== id);
            } else {
                const target = cart.find(item => item.id === id);
                if (!target) return;
                const maxAllowed = typeof target.stock === "number"
                    ? Math.min(target.stock, MAX_ITEM_QTY)
                    : MAX_ITEM_QTY;
                if (qty > maxAllowed) {
                    showGymToast(`Solo hay ${maxAllowed} unidad(es) disponibles de ${target.name}.`, "fa-circle-exclamation", "error");
                    return;
                }
                target.qty = qty;
            }
            saveCart();
            renderCart(id, index);
        };
        cartList.replaceChildren(...cart.map(item => cartRow(item, changeQuantity)));
        const empty = document.getElementById("cartEmpty");
        const actions = document.getElementById("cartActions");
        const headerCounter = document.getElementById("cartHeaderCounter");
        empty.hidden = cart.length > 0;
        actions.hidden = cart.length === 0;
        headerCounter.textContent = `${cart.reduce((sum, item) => sum + item.qty, 0)} unidades`;
        document.getElementById("cartSummaryTotal").textContent = soles(cart.reduce((sum, item) => sum + item.price * item.qty, 0));
        if (focusId) {
            const rowIndex = cart.findIndex(item => item.id === focusId);
            const buttons = cartList.children[rowIndex]?.querySelectorAll("button");
            const focus = buttons?.[focusIndex];
            if (focus && !focus.disabled) focus.focus();
            else if (buttons) Array.from(buttons).find(button => !button.disabled)?.focus();
            else (cartList.querySelector("button") || empty.querySelector("a")).focus();
        }
    };

    const reconcileCartWithLiveStock = async () => {
        if (!cart.length) return;
        try {
            const resp = await fetch("/cliente/api/productos/stock", { headers: { Accept: "application/json" } });
            if (!resp.ok || resp.redirected) return;
            const stockMap = await resp.json();
            if (!stockMap || typeof stockMap !== "object") return;
            let adjusted = false;
            const updated = [];
            for (const item of cart) {
                const liveStock = parseStock(stockMap[String(item.id)]);
                if (liveStock === null || liveStock <= 0) {
                    adjusted = true;
                    continue;
                }
                const maxAllowed = Math.min(liveStock, MAX_ITEM_QTY);
                if (item.qty > maxAllowed) {
                    adjusted = true;
                    updated.push({ ...item, qty: maxAllowed, stock: liveStock });
                } else {
                    updated.push({ ...item, stock: liveStock });
                }
            }
            cart = updated;
            saveCart();
            renderCart();
            renderCheckout(checkoutItems(cart));
            if (adjusted) {
                showGymToast("Ajustamos tu carrito al stock vigente disponible.", "fa-circle-info");
            }
        } catch {
            // Si falla la red, el backend igual valida stock al confirmar.
        }
    };

    window.addEventListener("gym:stock-updated", (event) => {
        const productId = Number(event?.detail?.productId);
        const stock = parseStock(event?.detail?.stock);
        if (!Number.isSafeInteger(productId) || stock === null) return;
        const existing = cart.find(p => p.id === productId);
        if (existing) {
            const maxAllowed = Math.min(stock, MAX_ITEM_QTY);
            if (maxAllowed <= 0) {
                cart = cart.filter(p => p.id !== productId);
                showGymToast(`${existing.name} se retiró del carrito porque se agotó su stock.`, "fa-circle-info");
            } else if (existing.qty > maxAllowed) {
                existing.qty = maxAllowed;
                existing.stock = stock;
                showGymToast(`Tu carrito se ajustó a ${maxAllowed} unidad(es) disponibles de ${existing.name}.`, "fa-circle-info");
            } else {
                existing.stock = stock;
            }
            saveCart();
            renderCart();
        } else {
            syncAddButtons();
        }
    });

    saveCart();
    renderCart();
    if (cartList || document.getElementById("checkoutItemsList")) {
        reconcileCartWithLiveStock();
    }

    const clearCartButton = document.getElementById("btnClearCart");
    clearCartButton?.addEventListener("click", () => {
        cart = [];
        saveCart();
        renderCart();
        document.querySelector("#cartEmpty a")?.focus();
    });

    document.querySelectorAll(".btn-quick-add-cart, #btnAddToCartDetail").forEach(btn => {
        btn.addEventListener("click", event => {
            event.preventDefault();
            const detail = btn.id === "btnAddToCartDetail";
            const qty = detail ? Number(document.getElementById("detailQtyInput")?.value) : 1;
            const liveStock = resolveButtonStock(btn);
            if (liveStock !== null && liveStock <= 0) {
                showGymToast("Este producto está agotado.", "fa-circle-exclamation", "error");
                syncAddButtons();
                return;
            }
            const item = itemFromData({ ...btn.dataset, stock: liveStock }, qty);
            if (!item) {
                showGymToast("El producto no está disponible.", "fa-circle-exclamation", "error");
                return;
            }
            const existing = cart.find(product => product.id === item.id);
            const currentInCart = existing?.qty || 0;
            const maxAllowed = liveStock !== null ? Math.min(liveStock, MAX_ITEM_QTY) : MAX_ITEM_QTY;
            const totalQuantity = currentInCart + item.qty;

            if (!Number.isSafeInteger(totalQuantity) || totalQuantity > maxAllowed) {
                const restante = Math.max(0, maxAllowed - currentInCart);
                const msg = restante === 0
                    ? `Ya tienes las ${maxAllowed} unidad(es) disponibles de ${item.name} en tu carrito.`
                    : `Solo puedes agregar ${restante} unidad(es) más de ${item.name} (stock disponible: ${maxAllowed}).`;
                showGymToast(msg, "fa-circle-exclamation", "error");
                syncAddButtons();
                return;
            }
            if (existing) Object.assign(existing, item, { qty: totalQuantity, stock: liveStock });
            else cart.push({ ...item, stock: liveStock });
            saveCart();
            if (detail) window.location.href = btn.href;
            else showGymToast(`${item.name} agregado al carrito (${totalQuantity}/${maxAllowed})`, "fa-cart-plus");
        });
    });

    renderCheckout(checkoutItems(cart));
    initPasarelaSimulada({
        getStoredCartItems: () => cart,
        onCartOrdered: () => {
            cart = [];
            saveCart();
        }
    });
}
