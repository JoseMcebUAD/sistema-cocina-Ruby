package com.cocinarubi.domain.service;

import com.cocinarubi.Constants;
import com.cocinarubi.DBConstants.DiaSemana;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.TamanoPorcion;
import com.cocinarubi.DBConstants.TipoComida;
import com.cocinarubi.dao.SuscripcionConsumoRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.ComidaPedido;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.SuscripcionConsumo;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.model.ConsumoSuscripcionAplicacion;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Resuelve cuánto descuenta la suscripción semanal de un pedido y deja constancia
 * de ese consumo. Es el análogo de {@link PedidoOfertaService} para suscripciones y
 * se engancha en los mismos dos tiempos de {@link PedidoService}: {@code detectar}
 * antes de calcular el total, {@code guardar} después del flush que da ids a las líneas.
 *
 * <p>Hasta esta clase la suscripción se vendía pero no se consumía: el checkout web
 * mostraba el total rebajado con lo que devolvía {@code simular()} y el pedido se
 * guardaba con el precio bruto, así que el cliente veía un número y se le cobraba otro.
 * Aquí el descuento pasa a aplicarse del lado del servidor, que es el único que puede
 * garantizar que coincida con lo que se cobra.</p>
 *
 * <p><b>El cliente no pide el descuento ni manda montos.</b> La cobertura se deriva del
 * {@code uuidCliente} del pedido —que en web ya viene forzado desde el token— y de los
 * precios del catálogo. Un campo en el request sería un vector para cobrarse de menos.</p>
 *
 * <p>Capa: Service — lógica de negocio.</p>
 */
@Service
public class PedidoSuscripcionService {

    /** Centinela para "no excluyas ningún pedido": en el alta todavía no hay id. */
    private static final int SIN_PEDIDO_QUE_EXCLUIR = 0;

    private final SuscripcionSemanalRepository suscripcionRepository;
    private final SuscripcionConsumoRepository consumoRepository;

    public PedidoSuscripcionService(SuscripcionSemanalRepository suscripcionRepository,
            SuscripcionConsumoRepository consumoRepository) {
        this.suscripcionRepository = suscripcionRepository;
        this.consumoRepository = consumoRepository;
    }

    /**
     * Líneas del pedido que la suscripción activa del cliente cubre hoy.
     *
     * <p>Devuelve lista vacía —y no lanza— en todos los casos en que no aplica: sin
     * {@code uuidCliente} (mostrador, comedor, pick-up capturado en cocina), sin
     * suscripción, suscripción todavía en {@code PENDIENTE_PAGO}, fuera del rango de
     * fechas, día no habilitado del paquete o cupo del día agotado. Un pedido que no
     * califica no es un error: se cobra completo, como siempre.</p>
     *
     * @param pedido           pedido en memoria, con las líneas ya pobladas
     * @param idPedidoExcluido id del pedido que se está editando, para que su propio
     *                         consumo previo no cuente como cupo ajeno; en el alta,
     *                         {@link #SIN_PEDIDO_QUE_EXCLUIR}
     */
    public List<ConsumoSuscripcionAplicacion> detectar(Pedido pedido, int idPedidoExcluido) {
        List<ConsumoSuscripcionAplicacion> aplicaciones = new ArrayList<>();

        String uuid = pedido.getUuidCliente();
        if (uuid == null || uuid.isBlank()) return aplicaciones;
        if (pedido.getComidasPedido().isEmpty()) return aplicaciones;

        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        Optional<SuscripcionSemanal> opt = suscripcionRepository
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        uuid, hoy);
        if (opt.isEmpty()) return aplicaciones;

        SuscripcionSemanal sub = opt.get();
        if (!cubreHoy(sub, hoy)) return aplicaciones;

        int cupoRestante = cupoDisponible(sub, hoy, idPedidoExcluido);
        if (cupoRestante <= 0) return aplicaciones;

        for (ComidaPedido linea : pedido.getComidasPedido()) {
            if (cupoRestante <= 0) break;
            if (!lineaElegible(linea)) continue;

            // Lo que la suscripción cubre es el precio al que esa línea se cobra, no
            // el precioMedia crudo del catálogo: si la comida trae descuento activo,
            // cubrir el precio de lista descontaría más de lo que la línea vale y el
            // total podría irse por debajo de cero.
            BigDecimal precioEfectivo = linea.isDescuento()
                    ? linea.getPrecioDescuento()
                    : linea.getPrecioUnitario();
            if (precioEfectivo == null || precioEfectivo.signum() <= 0) continue;

            aplicaciones.add(ConsumoSuscripcionAplicacion.builder()
                    .suscripcion(sub)
                    .comidaPedido(linea)
                    // Cada ComidaPedido es una unidad: el carrito manda una línea por
                    // media comida, no una línea con cantidad.
                    .unidades(1)
                    .montoCubierto(precioEfectivo)
                    .build());
            cupoRestante--;
        }

        return aplicaciones;
    }

    /** Alta: no hay pedido previo cuyo consumo haya que descontar del cupo. */
    public List<ConsumoSuscripcionAplicacion> detectar(Pedido pedido) {
        return detectar(pedido, SIN_PEDIDO_QUE_EXCLUIR);
    }

    /** Total que la suscripción le quita al pedido. */
    public BigDecimal sumarCobertura(List<ConsumoSuscripcionAplicacion> aplicaciones) {
        return aplicaciones.stream()
                .map(ConsumoSuscripcionAplicacion::getMontoCubierto)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Persiste el consumo ya con los ids reales de las líneas (fase 2).
     *
     * <p>Borra primero lo que ese pedido tuviera registrado: en una edición las
     * líneas se limpian y repueblan, así que el consumo anterior apunta a filas que
     * ya no existen y hay que rehacerlo, no acumularlo.</p>
     */
    public void guardar(Pedido guardado, List<ConsumoSuscripcionAplicacion> aplicaciones) {
        consumoRepository.borrarPorPedido(guardado.getIdPedido());
        if (aplicaciones.isEmpty()) return;

        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        List<SuscripcionConsumo> filas = new ArrayList<>(aplicaciones.size());
        for (ConsumoSuscripcionAplicacion aplicacion : aplicaciones) {
            filas.add(SuscripcionConsumo.builder()
                    .suscripcionSemanal(aplicacion.getSuscripcion())
                    .pedido(guardado)
                    .comidaPedido(aplicacion.getComidaPedido())
                    .fechaConsumo(hoy)
                    .unidades(aplicacion.getUnidades())
                    .montoCubierto(aplicacion.getMontoCubierto())
                    .build());
        }
        consumoRepository.saveAll(filas);
    }

    /**
     * Cupo que le queda hoy a la suscripción: el diario del paquete menos lo que ya
     * gastó, sin contar el pedido que se esté editando.
     *
     * <p>Esta resta es la regla «no acumulable por día» que la HU03 había dejado
     * anotada como pendiente: sin consumo persistido no había contra qué contar.</p>
     */
    public int cupoDisponible(SuscripcionSemanal sub, LocalDate dia, int idPedidoExcluido) {
        int gastado = consumoRepository.sumarUnidadesDelDia(
                sub.getIdSuscripcionSemanal(), dia, idPedidoExcluido);
        return Math.max(0, sub.getComidasPorDia() - gastado);
    }

    /**
     * Si la suscripción cubre algo en ese día: pagada, dentro del rango y en un día
     * habilitado del paquete.
     */
    public boolean cubreHoy(SuscripcionSemanal sub, LocalDate dia) {
        // CARD-146/149: la suscripción nace PENDIENTE_PAGO y solo la cocina la habilita.
        // Cubrir antes de esa confirmación sería regalar comida contra un pago que
        // nadie vio entrar.
        if (sub.getEstado() != null && sub.getEstado() != EstadoSuscripcion.ACTIVA) return false;

        LocalDate inicio = sub.getFechaInicio();
        if (inicio != null && dia.isBefore(inicio)) return false;

        LocalDate expiracion = sub.getFechaExpiracion();
        if (expiracion != null && dia.isAfter(expiracion)) return false;

        Set<DiaSemana> habilitados = Constants.parsearDiasSemana(sub.getDiasHabilitados());
        return habilitados.isEmpty() || habilitados.contains(DiaSemana.desde(dia.getDayOfWeek()));
    }

    /**
     * Una línea califica si es media porción de una comida fija y disponible: el
     * mismo filtro que aplica {@code SuscripcionSemanalService.simular()}, para que
     * lo que el checkout muestra y lo que el pedido cobra no puedan separarse.
     */
    private boolean lineaElegible(ComidaPedido linea) {
        if (linea.getTamanoPorcion() != TamanoPorcion.MEDIA) return false;
        Comida comida = linea.getComida();
        if (comida == null) return false;
        if (comida.getTipoComida() != TipoComida.FIJA) return false;
        return comida.getEstatus() == Estatus.DISPONIBLE;
    }
}
