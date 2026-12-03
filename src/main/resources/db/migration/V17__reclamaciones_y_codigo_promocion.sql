-- V17: Persistencia del Libro de Reclamaciones y código de cupón en Promociones

CREATE TABLE IF NOT EXISTS reclamaciones (
    id BIGSERIAL PRIMARY KEY,
    codigo VARCHAR(30) UNIQUE,
    tipo VARCHAR(20) NOT NULL,
    bien VARCHAR(20) NOT NULL,
    nombres VARCHAR(150) NOT NULL,
    documento VARCHAR(20) NOT NULL,
    email VARCHAR(120) NOT NULL,
    telefono VARCHAR(30),
    detalle VARCHAR(2000) NOT NULL,
    pedido VARCHAR(1000),
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    fecha_registro TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE promociones ADD COLUMN IF NOT EXISTS codigo VARCHAR(40);
CREATE UNIQUE INDEX IF NOT EXISTS ux_promociones_codigo
    ON promociones (UPPER(codigo))
    WHERE codigo IS NOT NULL AND codigo <> '';
