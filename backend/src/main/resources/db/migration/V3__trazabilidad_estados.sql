-- PYA-015: usuario responsable de cada transición del ítem (RN-16).

ALTER TABLE items_comanda
    ADD COLUMN preparado_por_id BIGINT,
    ADD COLUMN listo_por_id BIGINT,
    ADD COLUMN entregado_por_id BIGINT;

ALTER TABLE items_comanda
    ADD CONSTRAINT fk_items_preparado_por
        FOREIGN KEY (preparado_por_id)
        REFERENCES usuarios(id) ON DELETE RESTRICT,

    ADD CONSTRAINT fk_items_listo_por
        FOREIGN KEY (listo_por_id)
        REFERENCES usuarios(id) ON DELETE RESTRICT,

    ADD CONSTRAINT fk_items_entregado_por
        FOREIGN KEY (entregado_por_id)
        REFERENCES usuarios(id) ON DELETE RESTRICT;

-- NOT VALID: las filas anteriores a V3 tienen fechas sin usuario, y ese dato no se puede reconstruir.
-- Postgres no las revisa al crear el constraint, pero sí en cada INSERT o UPDATE posterior: un ítem
-- anterior a V3 con una fecha y sin su usuario ya no admite UPDATE (no se puede avanzar ni anular).
ALTER TABLE items_comanda
    ADD CONSTRAINT ck_items_preparado_por
        CHECK ((fecha_preparacion IS NULL) = (preparado_por_id IS NULL)) NOT VALID,

    ADD CONSTRAINT ck_items_listo_por
        CHECK ((fecha_listo IS NULL) = (listo_por_id IS NULL)) NOT VALID,

    ADD CONSTRAINT ck_items_entregado_por
        CHECK ((fecha_entrega IS NULL) = (entregado_por_id IS NULL)) NOT VALID;
