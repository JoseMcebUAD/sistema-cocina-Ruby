package com.cocinarubi.config;

import com.mercadopago.MercadoPagoConfig;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Configura el access token global del SDK de MercadoPago al arrancar la app
 * y expone las demas credenciales/propiedades a {@code MercadoPagoService}.
 * Capa: Config — bootstrap del cliente SDK.
 *
 * <p>El SDK de MP mantiene el token en una variable estatica
 * ({@link MercadoPagoConfig#setAccessToken(String)}), asi que basta con setearlo
 * una vez al startup. En dev el {@code application-dev.properties} lo deja vacio
 * y la app arranca igual; las llamadas reales fallaran con 401 de MP si no se
 * configura, pero eso es lo esperado sin credenciales de sandbox.</p>
 */
@Configuration
public class MercadoPagoProperties {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoProperties.class);

    @Value("${mercadopago.access-token:}")
    private String accessToken;

    @Value("${mercadopago.webhook-secret:}")
    private String webhookSecret;

    @Value("${mercadopago.notification-url:}")
    private String notificationUrl;

    @Value("${mercadopago.back-url-base:}")
    private String backUrlBase;

    @PostConstruct
    public void init() {
        if (accessToken == null || accessToken.isBlank()) {
            log.warn("MercadoPago: MP_ACCESS_TOKEN no configurado; las llamadas al SDK fallaran con 401 de MP");
            return;
        }
        MercadoPagoConfig.setAccessToken(accessToken);
        log.info("MercadoPago: SDK configurado (webhook-secret {}, notification-url {})",
                webhookSecret == null || webhookSecret.isBlank() ? "ausente" : "presente",
                notificationUrl == null || notificationUrl.isBlank() ? "ausente" : "presente");
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getWebhookSecret() {
        return webhookSecret;
    }

    public String getNotificationUrl() {
        return notificationUrl;
    }

    public String getBackUrlBase() {
        return backUrlBase;
    }
}
