package com.cocinarubi;

import com.cocinarubi.DBConstants.DiaSemana;

import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;

public class Constants {
    
    public static final ZoneId ZONA_MERIDA = ZoneId.of("America/Merida");

    // Configuración de impresora
    public static final String NOMBRE_IMPRESORA = "EPSON_TM-T88Vl";

    // Configuración de formato de factura térmica
    public static final int ANCHO_TICKET = 35; // Ancho en caracteres del ticket térmico
    public static final String SEPARADOR_TICKET = "----------------------------------------"; // 40 caracteres
    public static final String NUMERO_COCINA = "+52 9993-43-36-52"; // Número de celular de la cocina


    /**
     * Parsea el CSV de dias habilitados que guardan {@code suscripcion_semanal} y
     * {@code paquete_template} ("LUNES,MARTES,…") al set de {@link DiaSemana}.
     *
     * <p>Vive aqui y no en un service porque lo consultan dos flujos que no se
     * conocen entre si: la simulacion de cobertura del checkout y el consumo que se
     * persiste al crear el pedido. Que los dos lean el mismo parser es lo que evita
     * que el carrito prometa un dia que el cobro no reconoce.</p>
     *
     * <p>Un set vacio significa "sin restriccion de dias", que es como lo trata el
     * resto del codigo: los paquetes viejos no traian la columna.</p>
     */
    public static Set<DiaSemana> parsearDiasSemana(String csv) {
        Set<DiaSemana> dias = EnumSet.noneOf(DiaSemana.class);
        if (csv == null || csv.isBlank()) return dias;
        for (String token : csv.split(",")) {
            String limpio = token.trim().toUpperCase();
            if (limpio.isEmpty()) continue;
            // Un dia escrito mal en base no debe tumbar el alta de un pedido: se
            // ignora y la suscripcion queda, como mucho, sin cubrir ese dia.
            try {
                dias.add(DiaSemana.valueOf(limpio));
            } catch (IllegalArgumentException ignorado) {
                // sin accion deliberada
            }
        }
        return dias;
    }

    /**
     * Constructor privado para evitar instanciación.
     */
    private Constants() {
        throw new UnsupportedOperationException("Esta clase no puede ser instanciada");
    }
}
