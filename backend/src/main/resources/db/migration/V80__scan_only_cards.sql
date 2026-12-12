-- «Escanear» solo en los juegos de cartas: en el resto de hobbies se oculta de su menú (y con él,
-- los accesos directos del catálogo y de la colección). La administración lo puede volver a
-- mostrar en Administración › Hobbies › (hobby) › Menú. No pisa lo que ya se haya decidido a mano.
INSERT INTO hobby_menu_overrides (hobby_id, menu_item_id, visible)
SELECT h.id, m.id, false
FROM hobbies h
         CROSS JOIN menu_items m
WHERE m.route = '/h/:hobby/scan'
  AND m.hobby_id IS NULL
  AND h.slug <> 'tcg'
ON CONFLICT (hobby_id, menu_item_id) DO NOTHING;
