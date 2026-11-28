-- Cierre de la Fase 19 · Tiendas: se publican las novedades de 0.19.0 (ADR-060)
UPDATE releases SET published = true, released_on = DATE '2026-11-28' WHERE version = '0.19.0';
