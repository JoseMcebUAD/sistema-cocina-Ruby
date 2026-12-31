package com.suscripcion;

import com.cocinarubi.DBConstants.EstadoSuscripcion;
import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.TamanoPorcion;
import com.cocinarubi.DBConstants.TipoComida;
import com.cocinarubi.dao.SuscripcionConsumoRepository;
import com.cocinarubi.dao.SuscripcionSemanalRepository;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.ComidaPedido;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.SuscripcionSemanal;
import com.cocinarubi.domain.model.ConsumoSuscripcionAplicacion;
import com.cocinarubi.domain.service.PedidoSuscripcionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifica que la suscripción descuente lo que corresponde y, sobre todo, que no
 * descuente lo que no: antes de esta clase el consumo no existía y el checkout
 * mostraba un total que el cobro no respetaba.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PedidoSuscripcionServiceTest {

    private static final String UUID_CLIENTE = "uuid-cliente-con-suscripcion";

    @Mock private SuscripcionSemanalRepository suscripcionRepository;
    @Mock private SuscripcionConsumoRepository consumoRepository;

    private PedidoSuscripcionService servicio() {
        return new PedidoSuscripcionService(suscripcionRepository, consumoRepository);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Comida comidaFija(BigDecimal precioMedia) {
        return Comida.builder()
                .idComida(1)
                .precioMedia(precioMedia)
                .tipoComida(TipoComida.FIJA)
                .estatus(Estatus.DISPONIBLE)
                .build();
    }

    private ComidaPedido linea(Comida comida, TamanoPorcion tamano, BigDecimal precioUnitario) {
        return ComidaPedido.builder()
                .comida(comida)
                .tamanoPorcion(tamano)
                .precioUnitario(precioUnitario)
                .descuento(false)
                .build();
    }

    private Pedido pedidoCon(String uuid, ComidaPedido... lineas) {
        Pedido pedido = new Pedido();
        pedido.setUuidCliente(uuid);
        pedido.getComidasPedido().addAll(List.of(lineas));
        return pedido;
    }

    private SuscripcionSemanal suscripcionActiva(int comidasPorDia) {
        SuscripcionSemanal sub = new SuscripcionSemanal();
        sub.setIdSuscripcionSemanal(7);
        sub.setComidasPorDia(comidasPorDia);
        sub.setEstado(EstadoSuscripcion.ACTIVA);
        sub.setActivo(true);
        sub.setFechaInicio(LocalDate.now().minusDays(3));
        sub.setFechaExpiracion(LocalDate.now().plusDays(3));
        // Sin días habilitados = sin restricción, que es como lo tratan los paquetes viejos.
        sub.setDiasHabilitados(null);
        return sub;
    }

    private void conSuscripcion(SuscripcionSemanal sub) {
        when(suscripcionRepository
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(UUID_CLIENTE), any()))
                .thenReturn(Optional.of(sub));
    }

    // ── casos en que NO debe cubrir ──────────────────────────────────────────

    @Test
    @DisplayName("Pedido sin uuidCliente (mostrador/comedor) no consume suscripción")
    void sinUuidNoConsume() {
        Pedido pedido = pedidoCon(null, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
        verify(suscripcionRepository, never())
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        any(), any());
    }

    @Test
    @DisplayName("Cliente sin suscripción activa paga el precio completo")
    void sinSuscripcionNoConsume() {
        when(suscripcionRepository
                .findFirstByUuidClienteAndActivoTrueAndFechaExpiracionGreaterThanEqualOrderByFechaExpiracionDesc(
                        eq(UUID_CLIENTE), any()))
                .thenReturn(Optional.empty());

        Pedido pedido = pedidoCon(UUID_CLIENTE, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    @Test
    @DisplayName("Suscripción en PENDIENTE_PAGO no cubre: la cocina todavía no vio el pago")
    void pendienteDePagoNoCubre() {
        SuscripcionSemanal sub = suscripcionActiva(2);
        sub.setEstado(EstadoSuscripcion.PENDIENTE_PAGO);
        conSuscripcion(sub);

        Pedido pedido = pedidoCon(UUID_CLIENTE, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    @Test
    @DisplayName("Día fuera de los habilitados del paquete no cubre")
    void diaNoHabilitadoNoCubre() {
        SuscripcionSemanal sub = suscripcionActiva(2);
        // Un único día habilitado, elegido como el de mañana: hoy nunca cae dentro.
        String manana = com.cocinarubi.DBConstants.DiaSemana
                .desde(LocalDate.now().plusDays(1).getDayOfWeek()).name();
        sub.setDiasHabilitados(manana);
        conSuscripcion(sub);

        Pedido pedido = pedidoCon(UUID_CLIENTE, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    @Test
    @DisplayName("Cupo del día ya agotado por otro pedido no cubre (no acumulable por día)")
    void cupoAgotadoNoCubre() {
        SuscripcionSemanal sub = suscripcionActiva(2);
        conSuscripcion(sub);
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(2);

        Pedido pedido = pedidoCon(UUID_CLIENTE, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    @Test
    @DisplayName("Porción ENTERA no la cubre la suscripción: el paquete es de medias")
    void porcionEnteraNoCubre() {
        conSuscripcion(suscripcionActiva(2));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(0);

        Pedido pedido = pedidoCon(UUID_CLIENTE, linea(comidaFija(new BigDecimal("60.00")),
                TamanoPorcion.ENTERA, new BigDecimal("110.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    @Test
    @DisplayName("Comida ESPECIAL (no FIJA) no entra en la suscripción")
    void comidaEspecialNoCubre() {
        conSuscripcion(suscripcionActiva(2));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(0);

        Comida especial = Comida.builder()
                .idComida(9)
                .precioMedia(new BigDecimal("60.00"))
                .tipoComida(TipoComida.ESPECIAL)
                .estatus(Estatus.DISPONIBLE)
                .build();
        Pedido pedido = pedidoCon(UUID_CLIENTE,
                linea(especial, TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).isEmpty();
    }

    // ── casos en que SÍ cubre ────────────────────────────────────────────────

    @Test
    @DisplayName("Cubre hasta el cupo del día y deja el resto a precio normal")
    void cubreHastaElCupo() {
        conSuscripcion(suscripcionActiva(2));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(0);

        Comida comida = comidaFija(new BigDecimal("60.00"));
        Pedido pedido = pedidoCon(UUID_CLIENTE,
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")),
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")),
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        List<ConsumoSuscripcionAplicacion> consumos = servicio().detectar(pedido);

        assertThat(consumos).hasSize(2);
        assertThat(servicio().sumarCobertura(consumos)).isEqualByComparingTo("120.00");
    }

    @Test
    @DisplayName("Con descuento activo cubre el precio rebajado, no el de lista")
    void cubreElPrecioEfectivo() {
        conSuscripcion(suscripcionActiva(1));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(0);

        ComidaPedido conDescuento = ComidaPedido.builder()
                .comida(comidaFija(new BigDecimal("60.00")))
                .tamanoPorcion(TamanoPorcion.MEDIA)
                .precioUnitario(new BigDecimal("60.00"))
                .descuento(true)
                .precioDescuento(new BigDecimal("45.00"))
                .build();

        List<ConsumoSuscripcionAplicacion> consumos =
                servicio().detectar(pedidoCon(UUID_CLIENTE, conDescuento));

        // Cubrir los $60 de lista sobre una línea que se cobra a $45 descontaría
        // $15 de más y podría dejar el total del pedido por debajo de cero.
        assertThat(servicio().sumarCobertura(consumos)).isEqualByComparingTo("45.00");
    }

    @Test
    @DisplayName("Cupo parcialmente gastado: solo cubre lo que queda")
    void cupoParcial() {
        conSuscripcion(suscripcionActiva(3));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), anyInt())).thenReturn(2);

        Comida comida = comidaFija(new BigDecimal("60.00"));
        Pedido pedido = pedidoCon(UUID_CLIENTE,
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")),
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido)).hasSize(1);
    }

    @Test
    @DisplayName("Al editar, el consumo propio del pedido no cuenta como cupo ajeno")
    void edicionExcluyeSuPropioConsumo() {
        conSuscripcion(suscripcionActiva(2));
        when(consumoRepository.sumarUnidadesDelDia(eq(7), any(), eq(42))).thenReturn(0);

        Comida comida = comidaFija(new BigDecimal("60.00"));
        Pedido pedido = pedidoCon(UUID_CLIENTE,
                linea(comida, TamanoPorcion.MEDIA, new BigDecimal("60.00")));

        assertThat(servicio().detectar(pedido, 42)).hasSize(1);
        // La exclusión tiene que llegar al repo: si se consultara con 0, el consumo
        // que este mismo pedido dejó registrado contaría como gastado por otro y la
        // edición saldría sin descuento.
        verify(consumoRepository).sumarUnidadesDelDia(eq(7), any(), eq(42));
    }

    @Test
    @DisplayName("guardar() borra el consumo previo antes de registrar el nuevo")
    void guardarRehaceElConsumo() {
        Pedido pedido = new Pedido();
        pedido.setIdPedido(42);

        servicio().guardar(pedido, List.of());

        // Incluso sin cobertura hay que limpiar: una edición que saca la comida
        // cubierta del carrito debe liberar el cupo que había tomado.
        verify(consumoRepository).borrarPorPedido(42);
    }
}
