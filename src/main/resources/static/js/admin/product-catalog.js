const search = document.getElementById('buscarProductoAdmin');
const status = document.getElementById('filtroStockProducto');
const cards = [...document.querySelectorAll('#inventarioProductos [data-producto]')];
const empty = document.getElementById('inventarioVacio');

function normalize(text) {
    return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}

function filterProducts() {
    const query = normalize(search.value);
    let visible = 0;
    for (const card of cards) {
        const matches = normalize(card.dataset.producto).includes(query)
            && (!status.value || card.dataset.estado === status.value);
        card.classList.toggle('d-none', !matches);
        if (matches) visible++;
    }
    empty.hidden = visible !== 0;
}

search.addEventListener('input', filterProducts);
status.addEventListener('change', filterProducts);
filterProducts();
