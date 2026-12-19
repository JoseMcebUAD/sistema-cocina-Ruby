ALTER TABLE mercadopago_transaccion
    ADD COLUMN monto_comision DECIMAL(10, 2) NULL
        COMMENT 'Suma de comisiones cobradas por MP al vendedor (fee_details donde fee_payer=seller). NULL si el pago no tiene fee_details.'
        AFTER monto_neto;
