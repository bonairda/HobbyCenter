-- Fase 15 · traspaso a la colección al completar una transacción (ADR-053): cada parte lo
-- aplica una vez, si quiere, con POST /marketplace/transactions/{id}/collection.
ALTER TABLE marketplace_transactions
    ADD COLUMN seller_collection_at timestamptz,
    ADD COLUMN buyer_collection_at  timestamptz;
