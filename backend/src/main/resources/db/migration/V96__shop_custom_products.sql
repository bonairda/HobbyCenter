-- Productos propios de las tiendas (ADR-140): packs, lotes, cajas… que no son una ficha del catálogo.
-- Sin item llevan su nombre (item_title), su hobby, su sección, su descripción y sus fotos.
ALTER TABLE shop_products
    ALTER COLUMN item_id DROP NOT NULL,
    ADD COLUMN description    varchar(2000),
    ADD COLUMN photo_file_ids jsonb       NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN section        varchar(60),
    ADD CONSTRAINT shop_products_custom CHECK (item_id IS NOT NULL OR (item_title IS NOT NULL AND hobby_id IS NOT NULL));

-- La reserva o el pedido de un producto propio no tiene item
ALTER TABLE shop_reservations ALTER COLUMN item_id DROP NOT NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.12', DATE '2026-12-17', '{"es": "Packs y lotes en las tiendas", "en": "Packs and bundles in shops"}', '[
  {"type": "NEW", "text": {"es": "Las tiendas pueden vender productos propios que no están en el catálogo, como packs, lotes o cajas, con su nombre, fotos y descripción.", "en": "Shops can sell their own products that are not in the catalog, such as packs, bundles or boxes, with a name, photos and a description."}},
  {"type": "FIXED", "text": {"es": "Las actualizaciones de Steam ya no fallan con «Steam no responde» por un juego sin logros.", "en": "Steam updates no longer fail with “Steam is not responding” because of a game without achievements."}}
]'::jsonb, true);
