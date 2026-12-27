package com.cocinarubi.domain.mapper;

import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.dao.ClienteRepository;
import com.cocinarubi.dao.MercadoPagoTransaccionRepository;
import com.cocinarubi.domain.entity.MercadoPagoTransaccion;
import com.cocinarubi.domain.entity.Basico;
import com.cocinarubi.domain.entity.BasicoPedido;
import com.cocinarubi.DBConstants.TipoLineaCombo;
import com.cocinarubi.domain.entity.Combo;
import com.cocinarubi.domain.entity.ComboPedido;
import com.cocinarubi.domain.entity.ComboProducto;
import com.cocinarubi.domain.entity.Cliente;
import com.cocinarubi.domain.entity.ComidaPedido;
import com.cocinarubi.domain.entity.DesayunoPedido;
import com.cocinarubi.domain.entity.Pedido;
import com.cocinarubi.domain.entity.PedidoCocina;
import com.cocinarubi.domain.entity.PedidoDomicilio;
import com.cocinarubi.domain.entity.PedidoDomicilioCocina;
import com.cocinarubi.domain.entity.RegistroCliente;
import com.cocinarubi.domain.entity.ProductoCocinaPedido;
import com.cocinarubi.domain.service.ComboService;
import com.cocinarubi.presentation.dto.response.BasicoPedidoExtraResponseDTO;
import com.cocinarubi.presentation.dto.response.OfertaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.BasicoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.BasicoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComboPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComidaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ComplementoPredeterminadoComidaResponseDTO;
import com.cocinarubi.presentation.dto.response.ComplementoResponseDTO;
import com.cocinarubi.presentation.dto.response.DesayunoPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoCocinaResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoDomicilioCocinaResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoDomicilioResponseDTO;
import com.cocinarubi.presentation.dto.response.PedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.ProductoCocinaPedidoResponseDTO;
import com.cocinarubi.presentation.dto.response.TarifaEspecialAplicadaResponseDTO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Convierte entidades de dominio relacionadas con {@link Pedido} a sus DTOs de respuesta.
 *
 * <p>El mapeo es manual (sin MapStruct) para tener control explícito sobre qué campos se exponen
 * y cómo se calculan valores derivados (p.ej. el cambio al cliente). Cada método público puede
 * reutilizarse de forma aislada desde tests o desde otros mappers que compongan respuestas más grandes.
 *
 * <p>Las tres sub-entidades de entrega ({@link PedidoDomicilio}, {@link PedidoDomicilioCocina},
 * {@link PedidoCocina}) son mutuamente excluyentes en el dominio; en la respuesta se incluyen
 * como campos nullable y el frontend decide cuál renderizar según {@code tipoPedido} y
 * {@code pedidoCreadoDesde}.
 */
@Component
public class PedidoMapper {

    private final ComboService comboService;
    private final ClienteRepository clienteRepository;
    private final OfertaMapper ofertaMapper;
    private final MercadoPagoTransaccionRepository transaccionRepository;

    public PedidoMapper(ComboService comboService, ClienteRepository clienteRepository,
                        OfertaMapper ofertaMapper,
                        MercadoPagoTransaccionRepository transaccionRepository) {
        this.comboService = comboService;
        this.clienteRepository = clienteRepository;
        this.ofertaMapper = ofertaMapper;
        this.transaccionRepository = transaccionRepository;
    }

    /**
     * Resuelve el nombre del cliente con la misma precedencia que la vista {@code vista_resumen_pedido}:
     * {@code COALESCE(pedido_cocina.nombre_cliente, registro_cliente.nombre, cliente.nombre)}.
     *
     * <p>Los dos primeros ya viven en las entidades del pedido; el tercero (cliente WEB) solo se
     * alcanza por {@code uuidCliente}, porque {@link PedidoDomicilio} no modela una relación con
     * {@code Cliente}. {@code nombresPorUuid} permite pasar esos nombres precargados en lote al
     * mapear una página; si llega vacío se consulta el uuid suelto, que es el caso de un pedido solo.
     */
    private String resolverNombreCliente(Pedido pedido, Map<String, String> nombresPorUuid) {
        if (pedido.getPedidoCocina() != null && pedido.getPedidoCocina().getNombreCliente() != null) {
            return pedido.getPedidoCocina().getNombreCliente();
        }
        PedidoDomicilioCocina pdc = pedido.getPedidoDomicilioCocina();
        if (pdc != null && pdc.getRegistroCliente() != null && pdc.getRegistroCliente().getNombre() != null) {
            return pdc.getRegistroCliente().getNombre();
        }
        String uuid = pedido.getUuidCliente();
        if (uuid == null) return null;
        if (nombresPorUuid != null && nombresPorUuid.containsKey(uuid)) {
            return nombresPorUuid.get(uuid);
        }
        return clienteRepository.findByUuidCliente(uuid).map(Cliente::getNombre).orElse(null);
    }

    /**
     * Nombres de cliente de varios pedidos en una sola consulta, para mapear una página sin N+1.
     *
     * <p>Solo pide los uuid que van a necesitar la tabla {@code cliente}: los pedidos que ya traen
     * el nombre en sus propias entidades (los de cocina) no tocan la consulta.
     */
    public Map<String, String> precargarNombresCliente(List<Pedido> pedidos) {
        Set<String> uuids = pedidos.stream()
                .filter(p -> p.getPedidoCocina() == null || p.getPedidoCocina().getNombreCliente() == null)
                .map(Pedido::getUuidCliente)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (uuids.isEmpty()) return Map.of();
        Map<String, String> nombres = new HashMap<>();
        // El nombre puede ser NULL en BD, así que no se usa Collectors.toMap (lanza NPE con valor null).
        for (Object[] fila : clienteRepository.findNombresPorUuids(uuids)) {
            nombres.put((String) fila[0], (String) fila[1]);
        }
        return nombres;
    }

    public PedidoResponseDTO toResponseDTO(Pedido pedido) {
        return toResponseDTO(pedido, null);
    }

    /**
     * Variante para mapear en lote: {@code nombresPorUuid} viene de
     * {@link #precargarNombresCliente(List)} y evita una consulta por pedido.
     */
    public PedidoResponseDTO toResponseDTO(Pedido pedido, Map<String, String> nombresPorUuid) {
        List<ComidaPedidoResponseDTO> comidas = pedido.getComidasPedido().stream()
                .map(this::toComidaPedidoDTO).collect(Collectors.toList());
        List<DesayunoPedidoResponseDTO> desayunos = pedido.getDesayunosPedido().stream()
                .map(this::toDesayunoPedidoDTO).collect(Collectors.toList());
        List<BasicoPedidoResponseDTO> basicos = pedido.getBasicosPedido().stream()
                .map(this::toBasicoPedidoDTO).collect(Collectors.toList());
        List<ProductoCocinaPedidoResponseDTO> productos = pedido.getProductosCocina().stream()
                .map(this::toProductoCocinaPedidoDTO).collect(Collectors.toList());
        // Pre-computa nombres de productos de todos los combos en batch para evitar N+1 al mapear;
        // filtra nulls porque id_combo puede ser NULL (SET NULL) si el combo fue eliminado.
        List<Combo> combosEntidades = pedido.getCombosPedido().stream()
                .map(ComboPedido::getCombo)
                .filter(c -> c != null)
                .collect(Collectors.toList());
        Map<TipoLineaCombo, Map<Integer, String>> nombresCombo = combosEntidades.isEmpty()
                ? Map.of()
                : comboService.resolverNombresPara(combosEntidades);
        List<ComboPedidoResponseDTO> combos = pedido.getCombosPedido().stream()
                .map(cp -> toComboPedidoDTO(cp, nombresCombo))
                .collect(Collectors.toList());
        PedidoDomicilioResponseDTO domicilio = pedido.getPedidoDomicilio() != null
                ? toDomicilioDTO(pedido.getPedidoDomicilio())
                : null;
        PedidoDomicilioCocinaResponseDTO domicilioCocina = pedido.getPedidoDomicilioCocina() != null
                ? toDomicilioCocinaDTO(pedido.getPedidoDomicilioCocina())
                : null;
        PedidoCocinaResponseDTO pedidoCocina = pedido.getPedidoCocina() != null
                ? toPedidoCocinaDTO(pedido.getPedidoCocina())
                : null;

        // El cambio solo es calculable cuando el cliente pagó en efectivo; con pagos exactos
        // (tarjeta, transferencia) pagoClientePrincipal llega null y el frontend lo omite del ticket.
        BigDecimal cambio = null;
        if (pedido.getPagoClientePrincipal() != null && pedido.getPrecioFinalOrden() != null) {
            cambio = pedido.getPagoClientePrincipal().subtract(pedido.getPrecioFinalOrden());
        }

        List<TarifaEspecialAplicadaResponseDTO> tarifasEspeciales = pedido.getTarifasEspeciales().stream()
                .map(pte -> new TarifaEspecialAplicadaResponseDTO(
                        pte.getTarifaEspecial().getIdTarifaLluvia(),
                        pte.getTarifaEspecial().getNombreTarifa(),
                        pte.getPrecioTarifa()))
                .collect(Collectors.toList());

        PedidoResponseDTO dto = new PedidoResponseDTO(
                pedido.getIdPedido(),
                pedido.getMetodoPagoPrincipal(),
                pedido.getMetodoPagoSecundario(),
                pedido.getTipoPedido(),
                pedido.getFechaExpedicionPedido(),
                pedido.getPedidoCreadoDesde(),
                pedido.getPrecioFinalOrden(),
                pedido.getPagoClientePrincipal(),
                cambio,
                pedido.getUuidCliente(),
                pedido.isPagado(),
                pedido.isImpreso(),
                pedido.getComentario(),
                comidas, desayunos, basicos, productos, combos, domicilio, domicilioCocina, pedidoCocina
        );
        // Por setter y no por constructor: sumarle un parámetro obligaría a tocar todos los
        // llamadores y los tests, igual que ocurre con tarifasAplicadas.
        dto.setTarifasEspeciales(tarifasEspeciales);
        dto.setNombreCliente(resolverNombreCliente(pedido, nombresPorUuid));
        dto.setTipoDescuento(pedido.getTipoDescuento());
        // null mientras el pedido WEB sigue en la ventana de 3 min: la web lo usa
        // para derivar el estado "en_ventana" y bloquear la cancelación.
        dto.setConfirmadoCocinaEn(pedido.getConfirmadoCocinaEn());
        // HU33: la web calcula el countdown desde este instante en lugar de
        // fechaExpedicionPedido. Para MP sin pagar llega null y la UI muestra
        // "Esperando confirmación de pago" en vez del contador.
        dto.setFechaInicioVentana(pedido.getFechaInicioVentana());
        // Solo consulta transacciones MP para pedidos con ese método; evita hit innecesario
        // para el resto del catálogo (EFECTIVO, TARJETA, TRANSFERENCIA).
        if (MetodoPago.MERCADO_PAGO.equals(pedido.getMetodoPagoPrincipal())) {
            transaccionRepository
                    .findTopByTipoEntidadAndEntidadIdOrderByFechaRegistroDesc(
                            MercadoPagoTransaccion.TipoEntidad.PEDIDO, (long) pedido.getIdPedido())
                    .ifPresent(txn -> {
                        dto.setEstadoPagoMercadoPago(txn.getStatus());
                        dto.setFechaPagoMercadoPago(txn.getFechaAprobacion());
                        dto.setMontoNetoMp(txn.getMontoNeto());
                        dto.setMontoComisionMp(txn.getMontoComision());
                    });
        }
        if (!pedido.getOfertasPedido().isEmpty()) {
            List<OfertaPedidoResponseDTO> ofertasAplicadas = pedido.getOfertasPedido().stream()
                    .map(ofertaMapper::toOfertaPedidoResponse)
                    .collect(Collectors.toList());
            dto.setOfertasAplicadas(ofertasAplicadas);
        }
        return dto;
    }

    public ComboPedidoResponseDTO toComboPedidoDTO(ComboPedido cp,
                                                    Map<TipoLineaCombo, Map<Integer, String>> nombres) {
        Combo combo = cp.getCombo();
        // id_combo puede ser NULL si el combo fue eliminado (SET NULL migration V28)
        List<String> nombresProductos = new ArrayList<>(combo.getProductos().size());
        for (ComboProducto linea : combo.getProductos()) {
            String nombre = nombres.getOrDefault(linea.getTipoProducto(), Map.of())
                    .getOrDefault(linea.getIdProducto(), "(eliminado)");
            nombresProductos.add(nombre);
        }
        ComboPedidoResponseDTO dto = new ComboPedidoResponseDTO(
                cp.getIdComboPedido(),
                combo.getIdCombo(),
                combo.getDescripcion(),
                cp.getPrecioUnitario(),
                cp.getCantidad(),
                nombresProductos
        );
        dto.setDescuento(cp.isDescuento());
        dto.setPrecioDescuento(cp.getPrecioDescuento());
        dto.setNota(cp.getNota());
        return dto;
    }

    public ComidaPedidoResponseDTO toComidaPedidoDTO(ComidaPedido cp) {
        // id_complemento puede ser NULL (SET NULL) si el complemento fue eliminado
        List<ComplementoResponseDTO> complementos = cp.getComplementos().stream()
                .map(ccp -> {
                    var comp = ccp.getComplemento();
                    return new ComplementoResponseDTO(
                            comp != null ? comp.getIdComplemento() : null,
                            comp != null ? comp.getNombreComplemento() : "(eliminado)",
                            ccp.getPrecioUnitario(),
                            comp != null && comp.isCobrarSiempre());
                })
                .collect(Collectors.toList());
        // id_comida puede ser NULL (SET NULL) si la comida fue eliminada
        var comida = cp.getComida();
        // Complementos predeterminados de la comida del catálogo (no los elegidos en el pedido)
        List<ComplementoPredeterminadoComidaResponseDTO> predeterminados =
                comida == null || comida.getComplementosPredeterminados() == null
                        ? List.of()
                        : comida.getComplementosPredeterminados().stream()
                                .map(c -> new ComplementoPredeterminadoComidaResponseDTO(
                                        c.getIdComplementoPredeterminadoComida(),
                                        c.getComplemento().getIdComplemento(),
                                        c.getComplemento().getNombreComplemento(),
                                        c.getCantidad()))
                                .collect(Collectors.toList());
        ComidaPedidoResponseDTO dto = new ComidaPedidoResponseDTO(
                cp.getIdComidaPedido(),
                comida != null ? comida.getIdComida() : null,
                comida != null ? comida.getNombreComida() : "(eliminado)",
                cp.getPrecioUnitario(),
                cp.isDescuento(),
                cp.getPrecioDescuento(),
                cp.getTamanoPorcion(),
                complementos,
                predeterminados
        );
        dto.setNota(cp.getNota());
        return dto;
    }

    public DesayunoPedidoResponseDTO toDesayunoPedidoDTO(DesayunoPedido dp) {
        // id_desayuno puede ser NULL (SET NULL) si el desayuno fue eliminado
        var desayuno = dp.getDesayuno();
        DesayunoPedidoResponseDTO dto = new DesayunoPedidoResponseDTO(
                dp.getIdDesayunoPedido(),
                desayuno != null ? desayuno.getIdDesayuno() : null,
                desayuno != null ? desayuno.getNombreDesayuno() : "(eliminado)",
                dp.getPrecio()
        );
        dto.setDescuento(dp.isDescuento());
        dto.setPrecioDescuento(dp.getPrecioDescuento());
        dto.setNota(dp.getNota());
        return dto;
    }

    public BasicoPedidoResponseDTO toBasicoPedidoDTO(BasicoPedido bp) {
        Basico b = bp.getBasico();
        // id_basico puede ser NULL (SET NULL) si el básico fue eliminado
        BasicoResponseDTO basicoDTO = null;
        if (b != null) {
            // Los complementos de un Básico son fijos en el catálogo (no se eligen por línea de pedido
            // como en ComidaPedido), por eso se leen desde la entidad Basico y no desde BasicoPedido.
            // basico_complemento.id_complemento tiene CASCADE → si complemento se eliminó, la fila desaparece.
            List<ComplementoResponseDTO> comps = b.getComplementos().stream()
                    .map(bc -> new ComplementoResponseDTO(
                            bc.getComplemento().getIdComplemento(),
                            bc.getComplemento().getNombreComplemento(),
                            bc.getComplemento().getPrecioExtra(),
                            bc.getComplemento().isCobrarSiempre()))
                    .collect(Collectors.toList());
            // id_comida puede ser NULL (SET NULL) si la comida fue eliminada del catálogo
            var comida = b.getComida();
            basicoDTO = new BasicoResponseDTO(
                    b.getIdBasico(),
                    b.getUuidBasico(),
                    comida != null ? comida.getIdComida() : 0,
                    comida != null ? comida.getNombreComida() : "(eliminado)",
                    b.getDescripcion(),
                    b.isDestacado(),
                    b.getPrecioBasico(),
                    b.getEstatus(),
                    comps
            );
        }
        // id_complemento en basico_pedido_extra puede ser NULL (SET NULL) si el complemento fue eliminado
        List<BasicoPedidoExtraResponseDTO> extras = bp.getExtras().stream()
                .map(e -> {
                    var comp = e.getComplemento();
                    return new BasicoPedidoExtraResponseDTO(
                            e.getIdBasicoPedidoExtra(),
                            comp != null ? comp.getIdComplemento() : null,
                            comp != null ? comp.getNombreComplemento() : "(eliminado)",
                            e.getCantidad(),
                            e.getPrecio());
                })
                .collect(Collectors.toList());
        BasicoPedidoResponseDTO dto = new BasicoPedidoResponseDTO(bp.getIdBasicoPedido(), basicoDTO, bp.getPrecioUnitario(), extras);
        dto.setDescuento(bp.isDescuento());
        dto.setPrecioDescuento(bp.getPrecioDescuento());
        dto.setNota(bp.getNota());
        return dto;
    }

    public ProductoCocinaPedidoResponseDTO toProductoCocinaPedidoDTO(ProductoCocinaPedido pcp) {
        // id_producto_cocina puede ser NULL (SET NULL) si el producto fue eliminado
        var prod = pcp.getProductoCocina();
        ProductoCocinaPedidoResponseDTO dto = new ProductoCocinaPedidoResponseDTO(
                pcp.getIdProductoCocinaPedido(),
                prod != null ? prod.getIdProductoCocina() : null,
                prod != null ? prod.getNombreProducto() : "(eliminado)",
                pcp.getPrecioUnitario(),
                pcp.getCantidad()
        );
        dto.setDescuento(pcp.isDescuento());
        dto.setPrecioDescuento(pcp.getPrecioDescuento());
        dto.setNota(pcp.getNota());
        return dto;
    }

    public PedidoDomicilioResponseDTO toDomicilioDTO(PedidoDomicilio pd) {
        // La ruta puede ser null si se eliminó del catálogo después de crear el pedido.
        PedidoDomicilioResponseDTO dto = new PedidoDomicilioResponseDTO(
                pd.getRuta() != null ? pd.getRuta().getIdRuta() : 0,
                pd.getRuta() != null ? pd.getRuta().getNombre() : null,
                pd.getDireccion(),
                pd.getCodigo()
        );
        dto.setTarifa(pd.getTarifa());
        // El tiempo vive un nivel mas abajo, en el grupo de reparto de la ruta. Los dos null-check
        // son distintos: la ruta puede haberse borrado del catalogo, y una ruta viva puede no tener
        // grupo asignado todavia. Encadenarlo cuesta una consulta mas por ruta distinta, no por
        // pedido: OrdenRuta son pocas filas y la sesion las reusa dentro de la misma transaccion.
        dto.setTiempoEstimadoMin(
                pd.getRuta() != null && pd.getRuta().getOrdenRuta() != null
                        ? pd.getRuta().getOrdenRuta().getTiempoEstimadoMin()
                        : null);
        return dto;
    }

    public PedidoDomicilioCocinaResponseDTO toDomicilioCocinaDTO(PedidoDomicilioCocina pdc) {
        RegistroCliente rc = pdc.getRegistroCliente();
        PedidoDomicilioCocinaResponseDTO dto = new PedidoDomicilioCocinaResponseDTO(
                pdc.getIdPedido(),
                rc != null ? rc.getIdRegistroCliente() : null,
                rc != null ? rc.getNombre() : null,
                rc != null ? rc.getTelefono() : null,
                pdc.getRuta().getIdRuta(),
                pdc.getRuta().getNombre(),
                pdc.getDomicilio(),
                pdc.getPrecioTarifa()
        );
        return dto;
    }

    public PedidoCocinaResponseDTO toPedidoCocinaDTO(PedidoCocina pc) {
        return new PedidoCocinaResponseDTO(pc.getIdPedido(), pc.getNombreCliente());
    }
}