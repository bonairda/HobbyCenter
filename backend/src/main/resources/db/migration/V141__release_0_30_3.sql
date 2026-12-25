-- 0.30.3 · Más rápido con mucha gente (ADR-305) y pantallas más sencillas (ADR-306)

-- Una sola palabra para lo mismo: «lista de deseos» en vez de «wishlist»
UPDATE modules SET name_i18n = jsonb_set(name_i18n, '{es}', '"Lista de deseos"')
WHERE name_i18n ->> 'es' = 'Wishlist';
UPDATE menu_items SET label_i18n = jsonb_set(label_i18n, '{es}', '"Lista de deseos"')
WHERE label_i18n ->> 'es' = 'Wishlist';
UPDATE widget_definitions SET name_i18n = jsonb_set(name_i18n, '{es}', '"Lo que más quiero"')
WHERE name_i18n ->> 'es' = 'Wishlist top';
UPDATE hobbies SET description_i18n = replace(description_i18n::text, 'colección, wishlist y', 'colección, lista de deseos y')::jsonb
WHERE description_i18n ->> 'es' LIKE '%colección, wishlist y%';
UPDATE dashboard_templates SET description_i18n = replace(description_i18n::text, 'la wishlist.', 'la lista de deseos.')::jsonb
WHERE description_i18n ->> 'es' LIKE '%la wishlist.%';
UPDATE achievements SET description_i18n = replace(description_i18n::text, 'tu wishlist.', 'tu lista de deseos.')::jsonb
WHERE description_i18n ->> 'es' LIKE '%en tu wishlist.%';

-- El menú del avatar, más corto: «Contacto» está también dentro de Ayuda
UPDATE menu_items SET parent_id = '6f1e3c2a-81a1-4d6e-9a51-0c1b2d3e4f53', sort_order = 95
WHERE scope = 'USER' AND route = '/contact';

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.3', DATE '2026-12-25', '{"es": "Más rápido y más sencillo", "en": "Faster and simpler"}', '[
  {"type": "IMPROVED", "text": {"es": "Todo responde mucho antes cuando hay mucha gente a la vez, sobre todo las expansiones, las recomendaciones y el calendario.", "en": "Everything responds much sooner when many people are online, above all sets, recommendations and the calendar."}},
  {"type": "IMPROVED", "text": {"es": "El catálogo enseña antes las cosas: buscar, ordenar y filtrar ocupan menos, y «Proponer algo que falta» está en el menú de los tres puntos.", "en": "The catalogue gets to the point: search, sort and filters take less room, and “Suggest something missing” is in the three-dot menu."}},
  {"type": "IMPROVED", "text": {"es": "Si acabas de llegar, el inicio, el seguimiento, la colección y la lista de deseos te dicen por dónde empezar en vez de enseñarte cajas vacías.", "en": "If you are new, home, tracking, collection and wishlist tell you where to start instead of showing empty boxes."}},
  {"type": "IMPROVED", "text": {"es": "En Ajustes, el botón de guardar solo sale cuando has cambiado algo, y el tema, el idioma y la zona horaria se guardan solos.", "en": "In Settings, the save button only shows when you changed something, and theme, language and time zone save by themselves."}},
  {"type": "IMPROVED", "text": {"es": "Las mismas palabras en todas partes: «lista de deseos» y «dashboard».", "en": "The same words everywhere in the Spanish version."}}
]'::jsonb, true);
