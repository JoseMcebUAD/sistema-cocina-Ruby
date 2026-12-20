package com.cocinarubi.presentation.security;

import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.domain.service.JwtDenylistService;
import com.cocinarubi.presentation.filter.ClienteSessionFilter;
import com.cocinarubi.presentation.filter.CodigoClienteWebRateLimitFilter;
import com.cocinarubi.presentation.filter.CorrelationFilter;
import com.cocinarubi.presentation.filter.GlobalRateLimitFilter;
import com.cocinarubi.presentation.filter.LoginRateLimitFilter;
import com.cocinarubi.presentation.filter.PedidoWebRateLimitFilter;
import com.cocinarubi.presentation.filter.WebCsrfFilter;
import com.cocinarubi.util.IpUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtService jwtService;
    private final UsuarioDetailsService usuarioDetailsService;
    private final EntryPointNoAutorizado entryPointNoAutorizado;
    private final ManejadorAccesoDenegado manejadorAccesoDenegado;
    private final ObjectMapper objectMapper;
    private final IpUtils ipUtils;
    private final JwtDenylistService jwtDenylistService;

    @Value("${security.login.max-intentos:5}")
    private int loginMaxIntentos;

    public SecurityConfig(JwtService jwtService,
                          UsuarioDetailsService usuarioDetailsService,
                          EntryPointNoAutorizado entryPointNoAutorizado,
                          ManejadorAccesoDenegado manejadorAccesoDenegado,
                          ObjectMapper objectMapper,
                          IpUtils ipUtils,
                          JwtDenylistService jwtDenylistService) {
        this.jwtService = jwtService;
        this.usuarioDetailsService = usuarioDetailsService;
        this.entryPointNoAutorizado = entryPointNoAutorizado;
        this.manejadorAccesoDenegado = manejadorAccesoDenegado;
        this.objectMapper = objectMapper;
        this.ipUtils = ipUtils;
        this.jwtDenylistService = jwtDenylistService;
    }

    // ── Filtros registrados como @Bean (NO como @Component) ─────────────────
    // Si fueran @Component, Spring Boot los detectaría y los registraría dos veces:
    // una en el servlet container y otra aquí, ejecutando cada filtro dos veces por request.

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter() {
        return new JwtAuthenticationFilter(jwtService, usuarioDetailsService, jwtDenylistService);
    }

    @Bean
    public CorrelationFilter correlationFilter() {
        return new CorrelationFilter();
    }

    @Bean
    public LoginRateLimitFilter loginRateLimitFilter() {
        return new LoginRateLimitFilter(objectMapper, ipUtils, loginMaxIntentos);
    }

    @Bean
    public GlobalRateLimitFilter globalRateLimitFilter() {
        return new GlobalRateLimitFilter(objectMapper, ipUtils);
    }

    @Bean
    public PedidoWebRateLimitFilter pedidoWebRateLimitFilter() {
        return new PedidoWebRateLimitFilter(objectMapper, ipUtils);
    }

    @Bean
    public CodigoClienteWebRateLimitFilter codigoClienteWebRateLimitFilter() {
        return new CodigoClienteWebRateLimitFilter(objectMapper, ipUtils);
    }

    @Bean
    public ClienteSessionFilter clienteSessionFilter(ClienteRepository clienteRepository) {
        return new ClienteSessionFilter(clienteRepository, objectMapper);
    }

    @Bean
    public WebCsrfFilter webCsrfFilter() {
        return new WebCsrfFilter(objectMapper);
    }

    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(usuarioDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    // ── Cadena de seguridad ──────────────────────────────────────────────────

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ClienteSessionFilter clienteSessionFilter,
                                                   WebCsrfFilter webCsrfFilter) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session ->
                    session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> headers
                    .frameOptions(frame -> frame.deny())
                    .contentTypeOptions(Customizer.withDefaults())
                    .referrerPolicy(referrer ->
                            referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                    // HSTS: fuerza HTTPS por 1 año, incluye subdominios y habilita preload
                    .httpStrictTransportSecurity(hsts -> hsts
                            .includeSubDomains(true)
                            .maxAgeInSeconds(31536000)
                            .preload(true))
            )
            .authenticationProvider(authenticationProvider())
            .authorizeHttpRequests(auth -> auth

                    // ── Rutas públicas ────────────────────────────────────
                    // /webhooks/** acepta notificaciones de terceros (MercadoPago). La
                    // autenticacion no es JWT sino validacion HMAC en el controller.
                    .requestMatchers(
                            "/auth/**",
                            "/todos/**",
                            "/web/**",
                            "/menu-web/**",
                            "/webhooks/**",
                            "/v3/api-docs/**",
                            "/swagger-ui/**",
                            "/swagger-ui.html",
                            "/cocina-rubi-doc-api.html",
                            "/api-doc.html",
                            "/actuator/health"
                    ).permitAll()

                    .requestMatchers("/actuator/**").authenticated()

                    // ── GET de archivos, horarios y estado alta demanda: público (cliente web) ──────
                    .requestMatchers(HttpMethod.GET, "/files/**", "/horario-atencion/**", "/alta-demanda").permitAll()

                    // ── Solo JEFA_COCINA ──────────────────────────────────
                    .requestMatchers(
                            "/usuario/**",
                            "/auditoria/**",
                            "/estadisticas/**",
                            "/corte-caja/**",
                            "/fondo-caja/**"
                    ).hasRole("JEFA_COCINA")

                    // ── Ambos roles ───────────────────────────────────────
                    .requestMatchers(
                            "/alta-demanda",
                            "/alta-demanda/**",
                            "/anuncio/**",
                            "/basico/**",
                            "/auditoria/**",
                            "/estadisticas/**",
                            "/corte-caja/**",
                            "/busqueda-catalogo/**",
                            "/categoria/**",
                            "/cliente/**",
                            "/produccion/**",
                            "/codigoCliente/**",
                            "/comida/**",
                            "/complemento/**",
                            "/desayuno/**",
                            "/combo/**",
                            "/favoritoCliente/**",
                            "/files/**",
                            "/horario-atencion/**",
                            "/impresora/**",
                            "/inventarioComida/**",
                            "/menu-digital/**",
                            "/oferta/**",
                            "/paquete-template/**",
                            "/suscripcion-semanal/**",
                            "/pago-repartidor/**",
                            "/pedido/**",
                            "/producto-cocina/**",
                            "/registro-cliente/**",
                            "/ruta/**",
                            "/subcategoria/**",
                            "/tarifa-especial/**",
                            "/tarjeta-transferencia/**",
                            "/vista-resumen-pedido/**"
                    ).hasAnyRole("JEFA_COCINA", "COCINA")

                    // ── Cualquier otra ruta no especificada: denegada ────
                    .anyRequest().denyAll()
            )

            // ── Orden: GlobalRateLimit → PedidoWebRateLimit → CodigoClienteWebRateLimit → LoginRateLimit → Correlation → WebCsrf → ClienteSession → JWT → Spring ──
            .addFilterBefore(jwtAuthenticationFilter(), UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(clienteSessionFilter, JwtAuthenticationFilter.class)
            .addFilterBefore(webCsrfFilter, ClienteSessionFilter.class)
            .addFilterBefore(correlationFilter(), WebCsrfFilter.class)
            .addFilterBefore(loginRateLimitFilter(), CorrelationFilter.class)
            .addFilterBefore(codigoClienteWebRateLimitFilter(), LoginRateLimitFilter.class)
            .addFilterBefore(pedidoWebRateLimitFilter(), CodigoClienteWebRateLimitFilter.class)
            .addFilterBefore(globalRateLimitFilter(), PedidoWebRateLimitFilter.class)

            .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(entryPointNoAutorizado)
                    .accessDeniedHandler(manejadorAccesoDenegado)
            );

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();

        // Ajustar orígenes para producción
        config.setAllowedOriginPatterns(List.of(
                "https://api.cocinarubi.com",
                "https://api-test.cocinarubi.com",
                "https://carrito.cocinarubi.com",
                "https://carrito-test.cocinarubi.com",
                "https://cocinarubi.com"
        ));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-API-Key",
                "X-Correlation-ID", "X-Fingerprint"));
        config.setExposedHeaders(List.of("Authorization", "X-Correlation-ID",
                "X-RateLimit-Remaining", "Retry-After"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
