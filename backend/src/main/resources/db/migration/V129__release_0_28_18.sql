-- 0.28.18 (Fase 28)
-- De qué panel ajeno es copia: una sola por persona (ADR-263)
ALTER TABLE dashboards ADD COLUMN copied_from uuid REFERENCES dashboards (id) ON DELETE SET NULL;

-- Las copias ya hechas: mismo nombre, hobby y widgets que uno público de otra persona, sin plantilla
-- y más nuevas. Si hay varias, vale la última cambiada; las demás se quedan como paneles normales.
WITH shape AS (
    SELECT d.id, d.user_id, d.name, d.hobby_id, d.visibility, d.template_id, d.created_at, d.updated_at,
           array_agg(w.widget_code ORDER BY w.position) AS widgets
    FROM dashboards d JOIN dashboard_widgets w ON w.dashboard_id = d.id
    WHERE d.deleted_at IS NULL
    GROUP BY d.id),
pairs AS (
    SELECT DISTINCT ON (c.id) c.id, c.user_id, c.updated_at, s.id AS source
    FROM shape c JOIN shape s ON s.visibility = 'PUBLIC' AND s.user_id <> c.user_id AND s.name = c.name
        AND s.hobby_id IS NOT DISTINCT FROM c.hobby_id AND s.widgets = c.widgets AND s.created_at < c.created_at
    WHERE c.template_id IS NULL
    ORDER BY c.id, s.created_at),
latest AS (
    SELECT DISTINCT ON (user_id, source) id, source FROM pairs ORDER BY user_id, source, updated_at DESC, id)
UPDATE dashboards d SET copied_from = l.source FROM latest l WHERE d.id = l.id;

CREATE UNIQUE INDEX dashboards_copy_uk ON dashboards (user_id, copied_from) WHERE deleted_at IS NULL;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.18', DATE '2026-12-23', '{"es": "Borrar dashboards más rápido", "en": "Delete dashboards faster"}', '[
  {"type": "IMPROVED", "text": {"es": "Puedes borrar un dashboard desde «Mis dashboards», sin entrar a editarlo.", "en": "You can delete a dashboard from “My dashboards”, without opening the editor."}},
  {"type": "FIXED", "text": {"es": "«Usar este panel» ya no crea copias repetidas: si ya lo usas, abre la tuya.", "en": "“Use this dashboard” no longer creates repeated copies: if you already use it, it opens yours."}},
  {"type": "IMPROVED", "text": {"es": "Los dashboards de otras personas se ven con tus datos, y puedes guardarlos en los tuyos desde ahí.", "en": "Other people''s dashboards are shown with your data, and you can save them to yours from there."}},
  {"type": "NEW", "text": {"es": "Cuando haya una versión nueva verás un icono parpadeando en la barra de arriba. Púlsalo y la aplicación se actualiza.", "en": "When there is a new version you will see a blinking icon in the top bar. Tap it and the app updates."}},
  {"type": "IMPROVED", "text": {"es": "Compras y ventas tiene iconos más claros, y ahora dice «Registrar compra» y «Registrar venta».", "en": "Purchases and sales has clearer icons, and now says “Record a purchase” and “Record a sale”."}},
  {"type": "IMPROVED", "text": {"es": "En Compras y ventas, cada cosa sin vender dice cuánto ha subido o bajado desde que la compraste, en dinero y en porcentaje. Lo vendido, también con su porcentaje.", "en": "In Purchases and sales, everything unsold shows how much it has gone up or down since you bought it, in money and as a percentage. Sold items show their percentage too."}}
]'::jsonb, true);
