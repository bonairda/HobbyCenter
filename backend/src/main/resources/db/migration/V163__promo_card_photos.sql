-- 0.34.2 (ADR-354, ADR-355)

-- Se vuelven a pedir solo las cartas de Pokémon que no tienen foto (ADR-138)
UPDATE external_references r
SET checksum = NULL
FROM items i, integrations n
WHERE i.id = r.item_id AND n.id = r.integration_id AND n.code = 'TCGDEX' AND i.cover_file_id IS NULL;
UPDATE integrations n
SET last_sync_at = NULL
WHERE n.code = 'TCGDEX' AND EXISTS (SELECT 1 FROM external_references r WHERE r.integration_id = n.id AND r.checksum IS NULL);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.34.2', DATE '2026-12-28', '{"es": "Compras relacionadas y promos con foto", "en": "Linked purchases and promo pictures"}', '[
  {"type": "NEW", "text": {"es": "Si registras una compra, una venta o un intercambio de algo que no está en el catálogo, podrás relacionarlo cuando llegue. Los productos propios de las tiendas, también.", "en": "If you record a purchase, a sale or a trade of something that is not in the catalogue, you can link it once it arrives. Shops can do the same with their own products."}},
  {"type": "FIXED", "text": {"es": "Casi 400 cartas de Pokémon que no tenían foto ya la tienen, sobre todo promos.", "en": "Almost 400 Pokémon cards that had no picture now have one, mostly promos."}},
  {"type": "IMPROVED", "text": {"es": "Las cartas nuevas de Pokémon llegan solas al catálogo.", "en": "New Pokémon cards now reach the catalogue on their own."}}
]', true);
