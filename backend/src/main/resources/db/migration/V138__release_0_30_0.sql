-- 0.30.0 · Vender y comprar con porcentaje, en menos toques, y siempre un hobby elegido (ADR-295 a ADR-297).

-- Lo que valían en el mercado todas las unidades del lote el día de comprarlas y el de venderlas, en su
-- moneda: con ello se sabe a qué porcentaje salió. Y el idioma, en las cartas.
ALTER TABLE ledger_lots
    ADD COLUMN buy_value_cents bigint CHECK (buy_value_cents >= 0),
    ADD COLUMN sell_value_cents bigint CHECK (sell_value_cents >= 0),
    ADD COLUMN language varchar(2);

-- Las compras y ventas de varias cosas a la vez guardaban ya el valor de cada una en su línea
WITH lines AS (
    SELECT trade_id, side, language, unit_cents,
           row_number() OVER (PARTITION BY trade_id, side ORDER BY position) - 1 AS n,
           min(side) OVER (PARTITION BY trade_id) = max(side) OVER (PARTITION BY trade_id) AS only_money
    FROM ledger_trade_lines
)
UPDATE ledger_lots l
SET language         = x.language,
    buy_value_cents  = CASE WHEN x.only_money AND x.side = 'RECEIVED' THEN nullif(x.unit_cents, 0) * l.quantity END,
    sell_value_cents = CASE WHEN x.only_money AND x.side = 'GIVEN' THEN nullif(x.unit_cents, 0) * l.quantity END
FROM lines x
WHERE l.source = 'trade:' || x.trade_id || ':' || CASE x.side WHEN 'GIVEN' THEN 'g' ELSE 'r' END || x.n;

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.30.0', DATE '2026-12-24', '{"es": "Vender y tradear en dos toques", "en": "Sell and trade in two taps"}', '[
  {"type": "NEW", "text": {"es": "Al vender, comprar o tradear ves a qué porcentaje sale: si vale 100 y te pagan 80, al 80 %. Toca 100, 90, 80 o 70 % y el precio se pone solo.", "en": "When you sell, buy or trade you see at what percentage: if it is worth 100 and you get 80, that is 80%. Tap 100, 90, 80 or 70% and the price fills itself in."}},
  {"type": "NEW", "text": {"es": "Vende desde la tarjeta, la ficha o varias a la vez desde tu colección, sin salir de donde estás.", "en": "Sell from the card, the item page or several at once from your collection, without leaving the screen."}},
  {"type": "IMPROVED", "text": {"es": "Idiomas y ediciones se eligen con un toque, con todas las opciones a la vista.", "en": "Pick languages and editions with one tap, with every option in view."}},
  {"type": "IMPROVED", "text": {"es": "Compras y ventas, intercambios, gastos, retos, comunidades, dashboards y estadísticas van siempre hobby por hobby. Solo Inicio los junta.", "en": "Buying and selling, trades, spending, goals, communities, dashboards and stats now always go hobby by hobby. Only Home brings them together."}}
]'::jsonb, true);
