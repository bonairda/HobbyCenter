-- Quién puso cada item en una lista compartida (ADR-193). Null en lo anterior: no se sabe.
ALTER TABLE user_list_items ADD COLUMN added_by uuid;
