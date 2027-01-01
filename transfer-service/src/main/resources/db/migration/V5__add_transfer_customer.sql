-- The customer who asked for the transfer, and the only one who may look it up.
-- Null for transfers from before sign-in existed: nobody recorded who made them, so only admins see those.
ALTER TABLE transfer ADD COLUMN customer_id UUID;
