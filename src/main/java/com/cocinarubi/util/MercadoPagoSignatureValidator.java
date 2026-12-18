package com.cocinarubi.util;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/**
 * Valida la firma HMAC-SHA256 que MercadoPago envia en el header {@code x-signature}
 * de sus webhooks. Capa: Util — criptografia stateless sin dependencias de dominio.
 *
 * <p>Formato del header segun docs de MP:
 * {@code ts=1234567890,v1=abcdef...} (claves separadas por coma).</p>
 *
 * <p>Payload firmado: {@code "id:<data.id>;request-id:<x-request-id>;ts:<ts>;"}.
 * La firma se computa con HMAC-SHA256 usando el secreto del webhook configurado
 * en el panel de MP; el hex resultante se compara con el campo {@code v1} en
 * tiempo constante para evitar timing attacks.</p>
 */
@Component
public class MercadoPagoSignatureValidator {

    private static final String ALGORITMO = "HmacSHA256";

    /**
     * Verifica la firma del webhook.
     *
     * @param xSignature header {@code x-signature} tal como llego (con comas).
     * @param xRequestId header {@code x-request-id} del request.
     * @param dataId     id del recurso en {@code data.id} del body.
     * @param secret     secreto compartido configurado en MP (MP_WEBHOOK_SECRET).
     * @return {@code true} si la firma coincide; {@code false} en cualquier otro caso.
     */
    public boolean validar(String xSignature, String xRequestId, String dataId, String secret) {
        if (xSignature == null || xSignature.isBlank()) return false;
        if (xRequestId == null || xRequestId.isBlank()) return false;
        if (dataId == null || dataId.isBlank()) return false;
        if (secret == null || secret.isBlank()) return false;

        Map<String, String> partes = parsearHeader(xSignature);
        String ts = partes.get("ts");
        String v1 = partes.get("v1");
        if (ts == null || v1 == null) return false;

        String payload = "id:" + dataId + ";request-id:" + xRequestId + ";ts:" + ts + ";";
        String firmaCalculada = hmacSha256Hex(payload, secret);
        return firmaCalculada != null && constanteTimeEquals(firmaCalculada, v1);
    }

    private Map<String, String> parsearHeader(String header) {
        Map<String, String> out = new HashMap<>();
        for (String par : header.split(",")) {
            int eq = par.indexOf('=');
            if (eq <= 0 || eq == par.length() - 1) continue;
            out.put(par.substring(0, eq).trim(), par.substring(eq + 1).trim());
        }
        return out;
    }

    private String hmacSha256Hex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance(ALGORITMO);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITMO));
            byte[] bytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean constanteTimeEquals(String a, String b) {
        byte[] ba = a.getBytes(StandardCharsets.UTF_8);
        byte[] bb = b.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(ba, bb);
    }
}
