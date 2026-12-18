-- Dos items con el mismo título no son el mismo si cambia el año o, en las cartas, el juego, la
-- edición o el número (ADR-148). Un dato que falta en uno de los dos no los distingue. Las claves de
-- la edición salen de content_types.set_grouping; el año, de la fecha o del atributo «year».
CREATE FUNCTION hc_item_conflict(a_date date, a jsonb, b_date date, b jsonb, g jsonb) RETURNS boolean
    LANGUAGE sql IMMUTABLE PARALLEL SAFE
AS $$
SELECT coalesce(
           coalesce(extract(year FROM a_date)::text, nullif(a ->> 'year', ''))
               <> coalesce(extract(year FROM b_date)::text, nullif(b ->> 'year', '')), false)
    OR coalesce(nullif(a ->> (g ->> 'group'), '') <> nullif(b ->> (g ->> 'group'), ''), false)
    -- Otra fuente puede dar otro código a la misma edición: basta con que coincida el nombre
    OR coalesce(
           lower(coalesce(nullif(a ->> (g ->> 'key'), ''), a ->> (g ->> 'name')))
               <> lower(coalesce(nullif(b ->> (g ->> 'key'), ''), b ->> (g ->> 'name')))
           AND hc_unaccent(lower(coalesce(nullif(a ->> (g ->> 'name'), ''), a ->> (g ->> 'key'))))
               <> hc_unaccent(lower(coalesce(nullif(b ->> (g ->> 'name'), ''), b ->> (g ->> 'key')))), false)
    -- «025/165» y «25» son el mismo número
    OR coalesce(
           ltrim(lower(split_part(nullif(a ->> (g ->> 'number'), ''), '/', 1)), '0')
               <> ltrim(lower(split_part(nullif(b ->> (g ->> 'number'), ''), '/', 1)), '0'), false)
$$;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.15', DATE '2026-12-18', '{"es": "Todo sigue donde lo dejaste", "en": "Everything where you left it"}', '[
  {"type": "IMPROVED", "text": {"es": "Al importar tu colección se miran también el año y, en las cartas, la edición y el número. Si el fichero no los trae, se te pregunta en vez de elegir una carta cualquiera con ese nombre.", "en": "When you import your collection, the year is checked too and, for cards, the set and number. If the file does not include them, you are asked instead of any card with that name being picked."}},
  {"type": "IMPROVED", "text": {"es": "Dos items que se llaman igual ya no se dan por repetidos si son de otro año o de otra edición.", "en": "Two items with the same name are no longer taken for duplicates if they are from another year or set."}},
  {"type": "IMPROVED", "text": {"es": "Al volver atrás, cada pantalla sigue como la dejaste: filtros, búsqueda, pestaña y lo que ya habías cargado. Y tras guardar un item vuelves a donde estabas.", "en": "When you go back, every screen is as you left it: filters, search, tab and what you had already loaded. And after saving an item you return to where you were."}},
  {"type": "IMPROVED", "text": {"es": "El botón de guardar está siempre a la vista en los formularios largos.", "en": "The save button is always in sight on long forms."}},
  {"type": "IMPROVED", "text": {"es": "En las cartas, el móvil tiene un botón grande de «Escanear» en la barra de abajo que abre la cámara directamente.", "en": "For cards, phones get a big \"Scan\" button in the bottom bar that opens the camera straight away."}},
  {"type": "IMPROVED", "text": {"es": "Al escanear una carta ya no hay que encajarla: se encuentra sola en la imagen y se lee sin pulsar nada.", "en": "Scanning a card no longer needs lining up: it is found in the picture and read without tapping anything."}},
  {"type": "FIXED", "text": {"es": "La cámara arranca al entrar a escanear desde el móvil y, si no tiene permiso, te avisa y te ayuda a dárselo.", "en": "The camera starts as you open the scanner on a phone and, if it is not allowed, you are told and helped to allow it."}},
  {"type": "FIXED", "text": {"es": "En el inicio de cada hobby, «Sale pronto» ya no corta la fecha ni enseña una barra vertical.", "en": "On each hobby home, \"Coming soon\" no longer cuts off the date or shows a vertical scrollbar."}}
]'::jsonb, true);
