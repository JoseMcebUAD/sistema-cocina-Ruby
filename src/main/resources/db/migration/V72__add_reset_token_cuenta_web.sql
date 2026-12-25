ALTER TABLE cuenta_cliente_web
  ADD COLUMN reset_token_hash VARCHAR(255) NULL,
  ADD COLUMN reset_token_expiracion DATETIME NULL;
