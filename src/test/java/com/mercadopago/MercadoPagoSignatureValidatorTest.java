package com.mercadopago;

import com.cocinarubi.util.MercadoPagoSignatureValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MercadoPagoSignatureValidatorTest {

    private static final String SECRET = "test-secret-123";
    private static final String REQUEST_ID = "req-abc";
    private static final String DATA_ID = "999888777";
    private static final String TS = "1700000000";

    private MercadoPagoSignatureValidator validator;

    @BeforeEach
    void setUp() {
        validator = new MercadoPagoSignatureValidator();
    }

    @Test
    void firmaValida_pasa() {
        String payload = "id:" + DATA_ID + ";request-id:" + REQUEST_ID + ";ts:" + TS + ";";
        String v1 = hmac(payload, SECRET);
        String header = "ts=" + TS + ",v1=" + v1;

        assertTrue(validator.validar(header, REQUEST_ID, DATA_ID, SECRET));
    }

    @Test
    void firmaAlterada_falla() {
        String payload = "id:" + DATA_ID + ";request-id:" + REQUEST_ID + ";ts:" + TS + ";";
        String v1 = hmac(payload, SECRET);
        String alterada = v1.substring(0, v1.length() - 2) + "ff";
        String header = "ts=" + TS + ",v1=" + alterada;

        assertFalse(validator.validar(header, REQUEST_ID, DATA_ID, SECRET));
    }

    @Test
    void secretoDistinto_falla() {
        String payload = "id:" + DATA_ID + ";request-id:" + REQUEST_ID + ";ts:" + TS + ";";
        String v1 = hmac(payload, "otro-secreto");
        String header = "ts=" + TS + ",v1=" + v1;

        assertFalse(validator.validar(header, REQUEST_ID, DATA_ID, SECRET));
    }

    @Test
    void headerSinV1_falla() {
        assertFalse(validator.validar("ts=" + TS, REQUEST_ID, DATA_ID, SECRET));
    }

    @Test
    void camposNulos_fallan() {
        assertFalse(validator.validar(null, REQUEST_ID, DATA_ID, SECRET));
        assertFalse(validator.validar("ts=1,v1=aa", null, DATA_ID, SECRET));
        assertFalse(validator.validar("ts=1,v1=aa", REQUEST_ID, null, SECRET));
        assertFalse(validator.validar("ts=1,v1=aa", REQUEST_ID, DATA_ID, null));
        assertFalse(validator.validar("ts=1,v1=aa", REQUEST_ID, DATA_ID, "  "));
    }

    private static String hmac(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(out.length * 2);
            for (byte b : out) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
