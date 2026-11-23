-- Deuda técnica · Content: descripción en varios idiomas ({"es","en"}), como el título. La
-- columna description sigue siendo el texto original; la UI muestra la del idioma del usuario.
ALTER TABLE items ADD COLUMN description_i18n jsonb NOT NULL DEFAULT '{}'::jsonb;
