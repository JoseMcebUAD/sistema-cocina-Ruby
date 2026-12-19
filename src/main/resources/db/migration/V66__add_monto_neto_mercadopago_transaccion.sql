ALTER TABLE mercadopago_transaccion
    ADD COLUMN monto_neto DECIMAL(10, 2) NULL
        COMMENT 'Monto neto acreditado en cuenta tras comision MP (net_amount del SDK). NULL para pagos anteriores a esta migracion o en estados no aprobados.'
        AFTER monto;
