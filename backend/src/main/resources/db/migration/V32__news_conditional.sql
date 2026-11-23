-- Deuda técnica · Noticias: peticiones condicionales (ETag / Last-Modified) para no
-- descargar ni procesar un feed que no ha cambiado.
ALTER TABLE news_sources
    ADD COLUMN etag          varchar(300),
    ADD COLUMN last_modified varchar(100);
