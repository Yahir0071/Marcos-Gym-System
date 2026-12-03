-- Aplicar tras desplegar la version que resuelve nombres de archivos del catalogo.
-- Las URL externas y los valores sin correspondencia se conservan.
BEGIN;

WITH imagenes (referencia_anterior, archivo) AS (
    VALUES
        ('/img/Agua.jpeg', 'Agua.webp'),
        ('Agua.jpeg', 'Agua.webp'),
        ('/img/Alfajor.jpg', 'Alfajor.webp'),
        ('Alfajor.jpg', 'Alfajor.webp'),
        ('/img/Bandas.jpeg', 'Bandas.webp'),
        ('Bandas.jpeg', 'Bandas.webp'),
        ('/img/Barra de Vainilla.webp', 'Barra de Vainilla.webp'),
        ('/img/Bebida Naranja.jpg', 'Bebida Naranja.webp'),
        ('Bebida Naranja.jpg', 'Bebida Naranja.webp'),
        ('/img/Bebida.jpg', 'Bebida.webp'),
        ('Bebida.jpg', 'Bebida.webp'),
        ('/img/Botella Pro.webp', 'Botella Pro.webp'),
        ('/img/Brownie.jpg', 'Brownie.webp'),
        ('Brownie.jpg', 'Brownie.webp'),
        ('/img/Cinturon Power.jpeg', 'Cinturon Power.webp'),
        ('Cinturon Power.jpeg', 'Cinturon Power.webp'),
        ('/img/creatina.jpg', 'creatina.webp'),
        ('creatina.jpg', 'creatina.webp'),
        ('/img/Galleta de Arroz.webp', 'Galleta de Arroz.webp'),
        ('/img/Galonera.webp', 'Galonera.webp'),
        ('/img/Guantes de Entrenamiento.jpeg', 'Guantes de Entrenamiento.webp'),
        ('Guantes de Entrenamiento.jpeg', 'Guantes de Entrenamiento.webp'),
        ('/img/Muñequera.jpg', 'Muñequera.webp'),
        ('Muñequera.jpg', 'Muñequera.webp'),
        ('/img/Shaker Mezclador.webp', 'Shaker Mezclador.webp'),
        ('/img/shaker.jpg', 'shaker.webp'),
        ('shaker.jpg', 'shaker.webp'),
        ('/img/Snacks.webp', 'Snacks.webp'),
        ('/img/Sporade.jpeg', 'Sporade.webp'),
        ('Sporade.jpeg', 'Sporade.webp'),
        ('/img/Straps.jpeg', 'Straps.webp'),
        ('Straps.jpeg', 'Straps.webp'),
        ('/img/Tomatodo Termico.webp', 'Tomatodo Termico.webp'),
        ('/img/Twenty.webp', 'Twenty.webp'),
        ('/img/whey.jpg', 'whey.webp'),
        ('whey.jpg', 'whey.webp')
)
UPDATE public.productos AS p
SET imagen_url = i.archivo
FROM imagenes AS i
WHERE p.imagen_url = i.referencia_anterior;

-- Las subidas locales y los WebP que ya estaban en la carpeta del catalogo
-- conservan su archivo y solo pierden el prefijo de la ruta.
UPDATE public.productos
SET imagen_url = regexp_replace(imagen_url, '^/(img/productos|uploads/productos)/', '')
WHERE imagen_url ~* '^/(img/productos|uploads/productos)/[[:alnum:]_][[:alnum:]_. -]*\.(webp|jpe?g|png)$'
  AND strpos(imagen_url, '..') = 0;

COMMIT;
