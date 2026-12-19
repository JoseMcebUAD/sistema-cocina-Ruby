-- V65: Cambiar raw_notification de JSON a LONGTEXT.
-- MySQL error 3144 al insertar el output del SDK con charset 'binary' en columna JSON.
-- El campo es solo auditoría; no se usa con funciones JSON de MySQL.
ALTER TABLE mercadopago_transaccion
    MODIFY COLUMN raw_notification LONGTEXT NULL
        COMMENT 'Ultima respuesta del SDK Payment.find, para auditoria y debugging';
