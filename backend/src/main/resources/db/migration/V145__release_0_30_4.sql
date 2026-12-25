-- 0.30.4 · Cada sección del menú, con su módulo (ADR-312)

-- Lo que sirve para dos módulos sale con cualquiera de ellos
ALTER TABLE menu_items ADD COLUMN alternative_module varchar(30) REFERENCES modules (code);

-- «Listas» dependía de Colección y su propio módulo no contaba
UPDATE menu_items SET required_module = 'LISTS' WHERE scope = 'HOBBY' AND route = '/h/:hobby/lists';

-- Traer los datos de otra web y apuntar sesiones vale también para quien solo hace seguimiento
UPDATE menu_items SET alternative_module = 'TRACKING'
WHERE scope = 'HOBBY' AND route IN ('/h/:hobby/collection/import', '/h/:hobby/journal');

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.4', DATE '2026-12-25', '{"es": "Cada cosa en su módulo", "en": "Everything in its module"}', '[
  {"type": "FIXED", "text": {"es": "Las listas de un hobby ya no desaparecen si no lleva colección.", "en": "Lists in a hobby no longer disappear when it has no collection."}},
  {"type": "FIXED", "text": {"es": "Importar tus datos y el diario salen también en los hobbies donde solo haces seguimiento.", "en": "Importing your data and the journal also show in hobbies where you only track."}},
  {"type": "IMPROVED", "text": {"es": "En un hobby sin colección, las series y listas ya no preguntan cuáles tienes.", "en": "In a hobby without a collection, series and lists no longer ask which ones you own."}}
]', true);
