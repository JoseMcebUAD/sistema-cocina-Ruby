package com.cocinarubi.domain.service;

import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/**
 * Restringe el rol JEFA_COCINA a una sola sesion activa en todo el sistema.
 * Capa: Service — usa Redis para registrar y liberar la sesion activa.
 *
 * <p>La clave Redis {@code jefa:sesion:activa} almacena la sesion activa con una
 * TTL igual a la duracion maxima del token (24 h). Se escribe con
 * {@code SET NX} (setIfAbsent) para evitar condiciones de carrera.</p>
 *
 * <p>El valor es {@code username|jti|expEpochSegundos}: el {@code jti} y la
 * expiracion hacen falta para poder <b>revocar</b> el token de la sesion que se
 * desaloja al forzar el login; sin eso quedaban dos sesiones JEFA operando, la
 * nueva y la vieja con su token vivo hasta 24 h. Un valor sin separadores se
 * interpreta como username suelto, para que las claves escritas por la version
 * anterior sigan leyendose.</p>
 */
@Service
public class SesionUnicaJefaService {

    static final String CLAVE_SESION = "jefa:sesion:activa";
    private static final Duration TTL_JEFA = Duration.ofHours(24);

    private static final String SEPARADOR = "|";

    private final StringRedisTemplate redis;
    private final JwtDenylistService denylist;

    public SesionUnicaJefaService(StringRedisTemplate redis, JwtDenylistService denylist) {
        this.redis = redis;
        this.denylist = denylist;
    }

    /**
     * Verifica que no exista una sesion JEFA activa y registra la nueva.
     * Delegado al overload con {@code forzar=false}.
     */
    public void validarYRegistrar(UserDetails userDetails) {
        validarYRegistrar(userDetails, false, null, null);
    }

    /** Delega sin datos del token: la sesion no podra revocarse al forzar. */
    public void validarYRegistrar(UserDetails userDetails, boolean forzar) {
        validarYRegistrar(userDetails, forzar, null, null);
    }

    /**
     * Verifica que no exista una sesion JEFA activa de otro usuario y registra la nueva.
     * Solo actua si el usuario tiene el rol ROLE_JEFA_COCINA; ignora otros roles.
     *
     * <p>Con {@code forzar=true} <b>solo la misma JEFA</b> recupera el acceso: sirve
     * para la sesion "fantasma" que quedo registrada cuando el cliente perdio el token
     * sin pasar por logout. Si la sesion activa es de otra JEFA, se rechaza igual que
     * sin forzar: desalojar a otra persona desde el propio dispositivo seria un cierre
     * de sesion remoto, que esta HU declara fuera de alcance, y la regla 3 pide que la
     * sesion vigente cierre explicitamente.</p>
     *
     * <p>Al forzar, el token de la sesion desalojada se revoca en la denylist: la regla 1
     * pide que exista una sola sesion JEFA, y sin revocarlo el token anterior seguia
     * siendo valido hasta su expiracion natural.</p>
     *
     * @param forzar si es {@code true}, libera la sesion anterior <b>de esta misma JEFA</b>
     * @param jti identificador del token que se esta emitiendo; sin el, la sesion no se
     *            puede revocar mas tarde
     * @param expiracionToken momento en que el token caduca, para la TTL de la denylist
     * @throws BusinessException con codigo SESION_JEFA_ACTIVA si ya hay sesion activa y no
     *         se puede tomar
     */
    public void validarYRegistrar(UserDetails userDetails, boolean forzar,
                                  String jti, Instant expiracionToken) {
        boolean esJefa = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_JEFA_COCINA"::equals);

        if (!esJefa) return;

        String username = userDetails.getUsername();
        String valorActual = redis.opsForValue().get(CLAVE_SESION);

        if (valorActual != null) {
            if (!forzar || !username.equals(titularDe(valorActual))) {
                throw sesionJefaActiva();
            }
            // Misma JEFA recuperando su acceso: el token anterior deja de valer.
            revocarTokenDe(valorActual);
            redis.delete(CLAVE_SESION);
        }

        // SET NX: solo escribe si la clave no existe (atomico en Redis). Protege la
        // ventana entre el delete y este registro: si otra JEFA gano la carrera, falla.
        Boolean registrada = redis.opsForValue()
                .setIfAbsent(CLAVE_SESION, valorDeSesion(username, jti, expiracionToken), TTL_JEFA);

        if (Boolean.TRUE.equals(registrada)) return;

        throw sesionJefaActiva();
    }

    private BusinessException sesionJefaActiva() {
        return new BusinessException(
                "Ya existe una sesión activa con el rol JEFA. Cierra la sesión anterior para continuar.",
                HttpStatus.CONFLICT,
                ErrorCode.SESION_JEFA_ACTIVA
        );
    }

    /**
     * Arma el valor de la clave. Sin {@code jti} guarda solo el username: la sesion
     * queda registrada igual, pero no se podra revocar su token al forzar.
     */
    private String valorDeSesion(String username, String jti, Instant expiracionToken) {
        if (jti == null || jti.isBlank() || expiracionToken == null) return username;
        return username + SEPARADOR + jti + SEPARADOR + expiracionToken.getEpochSecond();
    }

    /** Username de la sesion registrada, venga el valor con token o sin el. */
    private String titularDe(String valor) {
        int corte = valor.indexOf(SEPARADOR);
        return corte < 0 ? valor : valor.substring(0, corte);
    }

    /**
     * Mete en la denylist el token de la sesion que se esta desalojando. Si el valor
     * no trae jti —clave vieja, o login sin token asociado— no hay nada que revocar.
     */
    private void revocarTokenDe(String valor) {
        String[] partes = valor.split("\\" + SEPARADOR);
        if (partes.length < 3) return;
        long segundosRestantes = Long.parseLong(partes[2]) - Instant.now().getEpochSecond();
        denylist.revocar(partes[1], segundosRestantes);
    }

    /**
     * Libera la sesion JEFA al hacer logout, solo si la clave pertenece al mismo usuario.
     * Evita borrar una sesion de otra JEFA que se haya registrado entretanto.
     */
    public void liberar(String username) {
        String valor = redis.opsForValue().get(CLAVE_SESION);
        if (valor != null && username.equals(titularDe(valor))) {
            redis.delete(CLAVE_SESION);
        }
    }

    /**
     * Consulta sin efectos secundarios si hay una sesion JEFA activa.
     * Usado por la logica de auto-impresion para decidir si enviar el evento STOMP.
     */
    public boolean hayJefaActiva() {
        return Boolean.TRUE.equals(redis.hasKey(CLAVE_SESION));
    }
}
