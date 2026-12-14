package com.cocinarubi.domain.service;

import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * Restringe el rol JEFA_COCINA a una sola sesion activa en todo el sistema.
 * Capa: Service — usa Redis para registrar y liberar la sesion activa.
 *
 * <p>La clave Redis {@code jefa:sesion:activa} almacena el username de la JEFA
 * con una TTL igual a la duracion maxima del token (24 h). Se escribe con
 * {@code SET NX} (setIfAbsent) para evitar condiciones de carrera.</p>
 */
@Service
public class SesionUnicaJefaService {

    static final String CLAVE_SESION = "jefa:sesion:activa";
    private static final Duration TTL_JEFA = Duration.ofHours(24);

    private final StringRedisTemplate redis;

    public SesionUnicaJefaService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Verifica que no exista una sesion JEFA activa y registra la nueva.
     * Delegado al overload con {@code forzar=false}.
     */
    public void validarYRegistrar(UserDetails userDetails) {
        validarYRegistrar(userDetails, false);
    }

    /**
     * Verifica que no exista una sesion JEFA activa de otro usuario y registra la nueva.
     * Solo actua si el usuario tiene el rol ROLE_JEFA_COCINA; ignora otros roles.
     *
     * <p>Cuando {@code forzar=true}, borra la clave Redis incondicionalmente antes de
     * registrar: permite que la misma JEFA recupere el acceso tras perder el token del
     * lado cliente sin haber llamado a logout (sesion "fantasma"). Solo una sesion
     * queda activa al final, igual que en el flujo normal.</p>
     *
     * @param forzar si es {@code true}, libera la sesion anterior sin importar quien la tenga
     * @throws BusinessException con codigo SESION_JEFA_ACTIVA si ya hay sesion activa y {@code forzar=false}
     */
    public void validarYRegistrar(UserDetails userDetails, boolean forzar) {
        boolean esJefa = userDetails.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_JEFA_COCINA"::equals);

        if (!esJefa) return;

        String username = userDetails.getUsername();

        if (forzar) {
            // Liberar sesion anterior incondicionalmente para permitir force-login
            redis.delete(CLAVE_SESION);
        }

        // SET NX: solo escribe si la clave no existe (atomico en Redis)
        Boolean registrada = redis.opsForValue()
                .setIfAbsent(CLAVE_SESION, username, TTL_JEFA);

        if (Boolean.TRUE.equals(registrada)) return;

        throw new BusinessException(
                "Ya existe una sesión activa con el rol JEFA. Cierra la sesión anterior para continuar.",
                HttpStatus.CONFLICT,
                ErrorCode.SESION_JEFA_ACTIVA
        );
    }

    /**
     * Libera la sesion JEFA al hacer logout, solo si la clave pertenece al mismo usuario.
     * Evita borrar una sesion de otra JEFA que se haya registrado entretanto.
     */
    public void liberar(String username) {
        String titular = redis.opsForValue().get(CLAVE_SESION);
        if (username.equals(titular)) {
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
