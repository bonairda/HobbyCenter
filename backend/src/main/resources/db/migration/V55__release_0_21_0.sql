-- Cierre de la Fase 21 · Catálogo y comunicación: se publican las novedades de 0.21.0 (ADR-060)
UPDATE releases SET published = true, released_on = DATE '2026-11-29' WHERE version = '0.21.0';
