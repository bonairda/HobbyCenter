-- 0.30.1 · Campos con diseño propio, reseña de un toque, un solo modo feria y lo que esperas en tu calendario
-- (ADR-298 a ADR-301). Sin cambios en las tablas.
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.1', DATE '2026-12-25', '{"es": "Todo más a mano", "en": "Everything closer at hand"}', '[
  {"type": "NEW", "text": {"es": "Lo que has marcado con la campanita sale en tu calendario como pendiente: en su día y, arriba, con los días que faltan.", "en": "What you marked with the bell shows in your calendar as pending: on its day and, at the top, with the days left."}},
  {"type": "IMPROVED", "text": {"es": "Hay un solo modo feria: cambia, vende o compra en la misma mesa. Elige de tu colección lo que das y toca a qué porcentaje.", "en": "There is just one fair mode: trade, sell or buy at the same table. Pick what you give from your collection and tap the percentage."}},
  {"type": "IMPROVED", "text": {"es": "Reseñar es tocar una nota. Si quieres contar algo más, el texto aparece después.", "en": "Reviewing is tapping a score. If you want to say more, the text box shows up afterwards."}},
  {"type": "IMPROVED", "text": {"es": "El seguimiento se marca con un toque, y el progreso se arrastra.", "en": "Set your tracking status with one tap, and drag your progress."}},
  {"type": "IMPROVED", "text": {"es": "Los campos para escribir tienen diseño nuevo y más separación.", "en": "Text fields have a new design and more room between them."}}
]'::jsonb, true);
