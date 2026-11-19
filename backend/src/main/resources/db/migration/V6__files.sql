-- Fase 4 · Files: metadatos de los ficheros subidos a S3 (ver Documentacion/04-modelo-datos.md#transversales)

CREATE TABLE files
(
    id              uuid PRIMARY KEY,
    owner_id        uuid         NOT NULL,
    bucket          varchar(100) NOT NULL,
    object_key      varchar(300) NOT NULL UNIQUE,
    original_name   varchar(255),
    content_type    varchar(100) NOT NULL,
    size_bytes      bigint       NOT NULL,
    checksum_sha256 varchar(64)  NOT NULL,
    width           int,
    height          int,
    purpose         varchar(20)  NOT NULL CHECK (purpose IN ('AVATAR', 'ITEM_IMAGE', 'POST_ATTACHMENT', 'LISTING_PHOTO')),
    visibility      varchar(10)  NOT NULL CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    created_by      uuid,
    updated_by      uuid,
    deleted_at      timestamptz
);
CREATE INDEX files_owner_idx ON files (owner_id, created_at DESC);
