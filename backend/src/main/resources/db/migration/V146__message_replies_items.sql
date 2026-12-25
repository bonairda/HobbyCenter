-- 0.30.4 · Mensajes: responder a uno concreto y enviar un item (ADR-313)

ALTER TABLE dm_messages
    ADD COLUMN reply_to uuid REFERENCES dm_messages (id) ON DELETE SET NULL,
    -- Item del catálogo (módulo Content): sin FK, como en el resto de módulos
    ADD COLUMN item_id  uuid;

CREATE INDEX dm_messages_reply_idx ON dm_messages (reply_to) WHERE reply_to IS NOT NULL;

UPDATE releases
SET title_i18n = '{"es": "Mensajes más cómodos y cada cosa en su módulo", "en": "Easier messages, and everything in its module"}',
    changes    = '[
  {"type": "NEW", "text": {"es": "Escribe a cualquiera desde Mensajes: eliges a la persona y se abre el chat.", "en": "Message anyone from Messages: pick the person and the chat opens."}},
  {"type": "NEW", "text": {"es": "En el chat puedes responder a un mensaje concreto y enviar un item con su portada.", "en": "In a chat you can reply to a specific message and send an item with its cover."}},
  {"type": "IMPROVED", "text": {"es": "Mensajes tiene nuevo diseño: tus chats y la conversación, a la vez en el ordenador y a pantalla completa en el móvil.", "en": "Messages has a new design: your chats next to the conversation on a computer, and full screen on a phone."}}
]'::jsonb || changes::jsonb
WHERE version = '0.30.4';
