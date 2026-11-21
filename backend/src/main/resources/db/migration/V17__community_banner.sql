-- Fase 10 (cierre de deuda): imagen de cabecera de las comunidades.
-- Ver Documentacion/04-modelo-datos.md y ADR-047.

ALTER TABLE communities ADD COLUMN banner_file_id uuid;

-- Propósito nuevo de fichero para imágenes de cabecera (formato ancho)
ALTER TABLE files DROP CONSTRAINT files_purpose_check;
ALTER TABLE files
    ADD CONSTRAINT files_purpose_check
        CHECK (purpose IN ('AVATAR', 'BANNER', 'ITEM_IMAGE', 'POST_ATTACHMENT', 'LISTING_PHOTO'));
