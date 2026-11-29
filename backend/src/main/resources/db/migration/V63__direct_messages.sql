-- Fase 24 · Mensajes directos entre personas y bandeja única (ADR-094).

-- Conversación entre dos personas (una por pareja: user_low < user_high)
CREATE TABLE dm_conversations
(
    id              uuid PRIMARY KEY,
    user_low        uuid        NOT NULL,
    user_high       uuid        NOT NULL,
    started_by      uuid        NOT NULL,
    last_message_at timestamptz NOT NULL,
    created_at      timestamptz NOT NULL,
    UNIQUE (user_low, user_high),
    CHECK (user_low < user_high)
);
CREATE INDEX dm_conversations_low_idx ON dm_conversations (user_low, last_message_at DESC);
CREATE INDEX dm_conversations_high_idx ON dm_conversations (user_high, last_message_at DESC);

CREATE TABLE dm_messages
(
    id              uuid PRIMARY KEY, -- UUID v7: ordena por fecha
    conversation_id uuid          NOT NULL REFERENCES dm_conversations (id) ON DELETE CASCADE,
    author_id       uuid          NOT NULL,
    body            varchar(2000) NOT NULL,
    created_at      timestamptz   NOT NULL,
    deleted_at      timestamptz
);
CREATE INDEX dm_messages_conversation_idx ON dm_messages (conversation_id, id DESC);
CREATE INDEX dm_messages_author_idx ON dm_messages (author_id);

-- Hasta dónde ha leído cada persona cada hilo de su bandeja (mensajes directos, compras del
-- mercado y reservas). source: DIRECT, MARKETPLACE, RESERVATION
CREATE TABLE inbox_reads
(
    user_id   uuid        NOT NULL,
    source    varchar(20) NOT NULL,
    thread_id uuid        NOT NULL,
    read_at   timestamptz NOT NULL,
    PRIMARY KEY (user_id, source, thread_id)
);

-- Se pueden reportar mensajes (los ve moderación al revisarlos)
ALTER TABLE reports DROP CONSTRAINT IF EXISTS reports_target_type_check;
ALTER TABLE reports ADD CONSTRAINT reports_target_type_check
    CHECK (target_type IN ('ITEM', 'USER', 'LIST', 'POST', 'ACTIVITY', 'COMMENT', 'LISTING', 'REVIEW', 'MESSAGE'));

-- Aviso de mensaje nuevo ({actor}: quien escribe)
INSERT INTO notification_templates (code, title_i18n, body_i18n)
VALUES ('DIRECT_MESSAGE', '{"es": "Mensaje de {actor}", "en": "Message from {actor}"}',
        '{"es": "Te ha escrito un mensaje. Ábrelo para responder.", "en": "They sent you a message. Open it to reply."}');

-- Menú: Mensajes (bandeja única), en el menú de la persona junto a Notificaciones
INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'USER', 'AUTHENTICATED', '{"es": "Mensajes", "en": "Messages"}', 'chat', '/messages', NULL, NULL, 12);
