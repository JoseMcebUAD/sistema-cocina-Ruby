package com.cocinarubi.presentation.strategy.strategyImplementation;

import com.cocinarubi.DBConstants.Estatus;
import com.cocinarubi.DBConstants.MetodoPago;
import com.cocinarubi.DBConstants.PedidoCreadoDesde;
import com.cocinarubi.DBConstants.TipoPedido;
import com.cocinarubi.dao.BasicoRepository;
import com.cocinarubi.dao.ComidaRepository;
import com.cocinarubi.dao.ComplementoRepository;
import com.cocinarubi.dao.DesayunoRepository;
import com.cocinarubi.dao.ComboRepository;
import com.cocinarubi.dao.OfertaRepository;
import com.cocinarubi.dao.ProductoCocinaRepository;
import com.cocinarubi.dao.RegistroClienteRepository;
import com.cocinarubi.dao.RutaRepository;
import com.cocinarubi.domain.entity.Basico;
import com.cocinarubi.domain.entity.Combo;
import com.cocinarubi.domain.entity.Comida;
import com.cocinarubi.domain.entity.Complemento;
import com.cocinarubi.domain.entity.Desayuno;
import com.cocinarubi.domain.entity.Oferta;
import com.cocinarubi.domain.entity.ProductoCocina;
import com.cocinarubi.domain.entity.Ruta;
import com.cocinarubi.exception.BusinessException;
import com.cocinarubi.exception.ErrorCode;
import com.cocinarubi.presentation.dto.request.BasicoPedidoDTO;
import com.cocinarubi.presentation.dto.request.ComboPedidoDTO;
import com.cocinarubi.presentation.dto.request.ComidaPedidoDTO;
import com.cocinarubi.presentation.dto.request.ComplementoPedidoDTO;
import com.cocinarubi.presentation.dto.request.DesayunoPedidoDTO;
import com.cocinarubi.presentation.dto.request.OfertaCocinaPedidoDTO;
import com.cocinarubi.presentation.dto.request.PedidoRequestDTO;
import com.cocinarubi.presentation.dto.request.ProductoCocinaPedidoDTO;
import com.cocinarubi.presentation.strategy.ValidationStrategy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.cocinarubi.Constants;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Valida la integridad estructural y referencial de un {@link com.cocinarubi.presentation.dto.request.PedidoRequestDTO}
 * antes de que el servicio construya la entidad de dominio.
 *
 * <p>Contratos validados:
 * <ul>
 *   <li><b>RF-025</b> – el pedido debe contener al menos una línea de producto.</li>
 *   <li>Coherencia entre {@code pedidoCreadoDesde}, {@code tipoPedido} y los campos de entrega:
 *       COCINA+DOMICILIO exige {@code idRegistroCliente}; COCINA+PICK_UP/MOSTRADOR exige {@code nombreCliente};
 *       WEB+DOMICILIO exige el objeto {@code domicilio}.</li>
 *   <li>Existencia en base de datos de cada referencia de catálogo (Comida, Desayuno, Básico,
 *       ProductoCocina, Complemento, Ruta, RegistroCliente).</li>
 * </ul>
 *
 * <p>Esta validación se ejecuta siempre; la confirmación de negocio ({@link PedidoConfirmationImp})
 * es la que puede saltarse para canales internos.
 */
@Component
public class PedidoValidationImp implements ValidationStrategy<PedidoRequestDTO> {

    private final ComidaRepository comidaRepository;
    private final DesayunoRepository desayunoRepository;
    private final BasicoRepository basicoRepository;
    private final ProductoCocinaRepository productoCocinaRepository;
    private final ComplementoRepository complementoRepository;
    private final RutaRepository rutaRepository;
    private final RegistroClienteRepository registroClienteRepository;
    private final ComboRepository comboRepository;
    private final OfertaRepository ofertaRepository;

    // Virtual threads (Java 21): un hilo virtual por tarea, sin pool fijo — ideal para I/O bloqueante.
    private static final Executor EXECUTOR_VALIDACION = Executors.newVirtualThreadPerTaskExecutor();

    // Carrito del link (canal WEB): tarjeta (terminal/datáfono), efectivo y MercadoPago.
    private static final Set<MetodoPago> METODOS_PAGO_WEB_PERMITIDOS =
            Set.of(MetodoPago.TARJETA, MetodoPago.EFECTIVO, MetodoPago.MERCADO_PAGO);

    public PedidoValidationImp(ComidaRepository comidaRepository,
                               DesayunoRepository desayunoRepository,
                               BasicoRepository basicoRepository,
                               ProductoCocinaRepository productoCocinaRepository,
                               ComplementoRepository complementoRepository,
                               RutaRepository rutaRepository,
                               RegistroClienteRepository registroClienteRepository,
                               ComboRepository comboRepository,
                               OfertaRepository ofertaRepository) {
        this.comidaRepository = comidaRepository;
        this.desayunoRepository = desayunoRepository;
        this.basicoRepository = basicoRepository;
        this.productoCocinaRepository = productoCocinaRepository;
        this.complementoRepository = complementoRepository;
        this.rutaRepository = rutaRepository;
        this.registroClienteRepository = registroClienteRepository;
        this.comboRepository = comboRepository;
        this.ofertaRepository = ofertaRepository;
    }

    @Override
    public void validarPost(PedidoRequestDTO dto) {
        List<CompletableFuture<Void>> tareas = List.of(
                CompletableFuture.runAsync(() -> validarAlMenosUnProducto(dto),       EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarConsistenciaDomicilio(dto),   EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarLineasComida(dto),            EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarLineasDesayuno(dto),          EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarLineasBasico(dto),            EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarLineasProductoCocina(dto),    EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarCombosDisponibles(dto),       EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarDomicilioWeb(dto),            EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarRutaDomicilioCocina(dto),     EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarRegistroCliente(dto),         EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarMetodosPagoNoDuplicados(dto), EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarMetodosPagoPermitidosWeb(dto),EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarPagoClienteNoExcedaTotal(dto),EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarPreciosCocina(dto),           EXECUTOR_VALIDACION),
                CompletableFuture.runAsync(() -> validarOfertasCocina(dto),           EXECUTOR_VALIDACION)
        );
        try {
            CompletableFuture.allOf(tareas.toArray(new CompletableFuture[0])).join();
        } catch (CompletionException ex) {
            Throwable causa = ex.getCause();
            if (causa instanceof BusinessException be) {
                throw be;
            }
            throw new BusinessException(
                    "El pedido es incorrecto, por favor verifique su pedido",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    /** RF-025: el pedido debe tener al menos una línea de algún tipo. */
    private void validarAlMenosUnProducto(PedidoRequestDTO dto) {
        boolean tieneProductos = !dto.getComidas().isEmpty()
                || !dto.getDesayunos().isEmpty()
                || !dto.getBasicos().isEmpty()
                || !dto.getProductosCocina().isEmpty()
                || !dto.getCombos().isEmpty();
        if (!tieneProductos) {
            throw new BusinessException(
                    "El pedido debe incluir al menos un producto",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    /**
     * Verifica coherencia entre {@code tipoPedido}, {@code pedidoCreadoDesde} y los campos de entrega.
     *
     * <p>Para COCINA: DOMICILIO exige {@code idRegistroCliente}; PICK_UP/MOSTRADOR exigen {@code nombreCliente}.
     * Para WEB: DOMICILIO exige el objeto {@code domicilio}.
     */
    private void validarConsistenciaDomicilio(PedidoRequestDTO dto) {
        boolean esCocina = dto.getPedidoCreadoDesde() == PedidoCreadoDesde.COCINA;
        boolean esDomicilio = dto.getTipoPedido() == TipoPedido.DOMICILIO;

        if (esCocina) {
            if (esDomicilio) {
                if (dto.getPedidoDomicilioCocina() == null) {
                    throw new BusinessException(
                            "Un pedido COCINA a domicilio requiere los datos de domicilio ('pedidoDomicilioCocina')",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
                }

            } 
            else {
                //verfi
                if (dto.getNombreCliente() == null || dto.getNombreCliente().isBlank()) {
                    throw new BusinessException(
                            "Un pedido COCINA de tipo PICK_UP o MOSTRADOR requiere el nombre del cliente ('nombreCliente')",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
                }
            }
        } else {
            if (dto.getPedidoDomicilioCocina() != null) {
                throw new BusinessException(
                        "Un pedido WEB no puede incluir el campo 'pedidoDomicilioCocina'",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
            if (esDomicilio) {
                if (dto.getDomicilio() == null) {
                    throw new BusinessException(
                            "Un pedido WEB a domicilio requiere los datos de entrega de domicilio",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
                }

            } else if(dto.getTipoPedido() == TipoPedido.MOSTRADOR){
                throw new BusinessException(
                            "El pedido de carrito no puede ser por mostrador, por favor modifica el tipo de envío",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);

            }else {
                if (dto.getDomicilio() != null) {
                    throw new BusinessException(
                            "Solo los pedidos WEB a domicilio pueden incluir el campo 'domicilio'",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
                }
            }
        }
    }

    private void validarLineasComida(PedidoRequestDTO dto) {
        for (ComidaPedidoDTO linea : dto.getComidas()) {
            Comida comida = comidaRepository.findById(linea.getIdComida())
                    .orElseThrow(() -> new BusinessException(
                            "La comida " + linea.getIdComida() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (comida.getEstatus() != Estatus.DISPONIBLE) {
                throw new BusinessException(
                        "La comida " + comida.getNombreComida() + " no está disponible",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
            for (ComplementoPedidoDTO comp : linea.getComplementos()) {
                Complemento complemento = complementoRepository.findById(comp.getIdComplemento())
                        .orElseThrow(() -> new BusinessException(
                                "El complemento " + comp.getIdComplemento() + " no existe",
                                HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
                if (complemento.getEstatus() != Estatus.DISPONIBLE) {
                    throw new BusinessException(
                            "El complemento " + complemento.getNombreComplemento() + " no está disponible",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
                }
            }
        }
    }

    private void validarLineasDesayuno(PedidoRequestDTO dto) {
        for (DesayunoPedidoDTO linea : dto.getDesayunos()) {
            Desayuno desayuno = desayunoRepository.findById(linea.getIdDesayuno())
                    .orElseThrow(() -> new BusinessException(
                            "El desayuno " + linea.getIdDesayuno() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (desayuno.getEstatus() != Estatus.DISPONIBLE) {
                throw new BusinessException(
                        "El desayuno " + desayuno.getNombreDesayuno() + " no está disponible",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }

    private void validarLineasBasico(PedidoRequestDTO dto) {
        for (BasicoPedidoDTO linea : dto.getBasicos()) {
            Basico basico = basicoRepository.findById(linea.getIdBasico())
                    .orElseThrow(() -> new BusinessException(
                            "El básico " + linea.getIdBasico() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (basico.getEstatus() != Estatus.DISPONIBLE) {
                throw new BusinessException(
                        "El básico " + basico.getDescripcion() + " no está disponible",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }

    private void validarLineasProductoCocina(PedidoRequestDTO dto) {
        for (ProductoCocinaPedidoDTO linea : dto.getProductosCocina()) {
            ProductoCocina producto = productoCocinaRepository.findById(linea.getIdProductoCocina())
                    .orElseThrow(() -> new BusinessException(
                            "El producto de cocina " + linea.getIdProductoCocina() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (producto.getEstatus() != Estatus.DISPONIBLE) {
                throw new BusinessException(
                        "El producto de cocina " + producto.getNombreProducto() + " no está disponible",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }

    private void validarDomicilioWeb(PedidoRequestDTO dto) {
        if (dto.getDomicilio() == null) return;
        Integer idRuta = dto.getDomicilio().getIdRuta();
        Ruta ruta = rutaRepository.findById(idRuta)
                .orElseThrow(() -> new BusinessException(
                        "La ruta " + idRuta + " no existe",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
        if (!ruta.isActive()) {
            throw new BusinessException(
                    "La ruta " + ruta.getNombre() + " no está disponible",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    private void validarRutaDomicilioCocina(PedidoRequestDTO dto) {
        if (dto.getPedidoDomicilioCocina() == null) return;
        Integer idRuta = dto.getPedidoDomicilioCocina().getIdRuta();
        Ruta ruta = rutaRepository.findById(idRuta)
                .orElseThrow(() -> new BusinessException(
                        "La ruta " + idRuta + " no existe",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
        if (!ruta.isActive()) {
            throw new BusinessException(
                    "La ruta " + ruta.getNombre() + " no está disponible",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    private void validarRegistroCliente(PedidoRequestDTO dto) {
        if (dto.getPedidoDomicilioCocina() == null) return;
        Integer idRegistroCliente = dto.getPedidoDomicilioCocina().getIdRegistroCliente();
        registroClienteRepository
                .findById(idRegistroCliente)
                .orElseThrow(() -> new BusinessException(
                        "El cliente especificado no existe, por favor verificar que sea un cliente dentro del sistema",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
    }

    private void validarMetodosPagoNoDuplicados(PedidoRequestDTO dto) {
        if (dto.getMetodoPagoSecundario() == null) return;
        if (dto.getMetodoPagoSecundario() == dto.getMetodoPagoPrincipal()) {
            throw new BusinessException(
                    "El método de pago secundario no puede ser igual al método de pago principal",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    /**
     * Solo canal WEB (carrito del link): rechaza métodos de pago distintos a TARJETA y EFECTIVO
     * tanto en el principal como en el secundario. El dashboard interno (COCINA) no se ve afectado.
     */
    private void validarMetodosPagoPermitidosWeb(PedidoRequestDTO dto) {
        if (dto.getPedidoCreadoDesde() != PedidoCreadoDesde.WEB) return;

        if (dto.getMetodoPagoPrincipal() != null
                && !METODOS_PAGO_WEB_PERMITIDOS.contains(dto.getMetodoPagoPrincipal())) {
            throw new BusinessException(
                    "El método de pago '" + dto.getMetodoPagoPrincipal()
                            + "' no está disponible en el carrito del link. "
                            + "Solo se aceptan TARJETA, EFECTIVO y MERCADO_PAGO.",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
        if (dto.getMetodoPagoSecundario() != null
                && !METODOS_PAGO_WEB_PERMITIDOS.contains(dto.getMetodoPagoSecundario())) {
            throw new BusinessException(
                    "El método de pago secundario '" + dto.getMetodoPagoSecundario()
                            + "' no está disponible en el carrito del link. "
                            + "Solo se aceptan TARJETA, EFECTIVO y MERCADO_PAGO.",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    private void validarCombosDisponibles(PedidoRequestDTO dto) {
        for (ComboPedidoDTO linea : dto.getCombos()) {
            Combo combo = comboRepository.findById(linea.getIdCombo())
                    .orElseThrow(() -> new BusinessException(
                            "El combo " + linea.getIdCombo() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (combo.getEstatus() != Estatus.DISPONIBLE) {
                throw new BusinessException(
                        "El combo " + combo.getDescripcion() + " no está disponible",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }

    /**
     * Verifica que el pago del cliente no supere el precio final de la orden
     * (suma de líneas de comida + complementos, desayunos, básicos, productos de cocina
     * y la tarifa de domicilio cocina si aplica).
     */
    private void validarPagoClienteNoExcedaTotal(PedidoRequestDTO dto) {
        if (dto.getPagoClientePrincipal() == null) return;

        BigDecimal precioFinalOrden = calcularPrecioFinalOrden(dto);

        if (dto.getPagoClientePrincipal().compareTo(precioFinalOrden) > 0) {
            throw new BusinessException(
                    "El pago del cliente (" + dto.getPagoClientePrincipal()
                            + ") no puede ser mayor al precio final de la orden ("
                            + precioFinalOrden + ")",
                    HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
        }
    }

    private BigDecimal calcularPrecioFinalOrden(PedidoRequestDTO dto) {
        BigDecimal total = BigDecimal.ZERO;

        for (ComidaPedidoDTO comida : dto.getComidas()) {
            if (comida.getPrecioUnitario() != null) {
                total = total.add(comida.getPrecioUnitario());
            }
            for (ComplementoPedidoDTO comp : comida.getComplementos()) {
                if (comp.getPrecioUnitario() != null) {
                    total = total.add(comp.getPrecioUnitario());
                }
            }
        }
        for (DesayunoPedidoDTO desayuno : dto.getDesayunos()) {
            if (desayuno.getPrecio() != null) {
                total = total.add(desayuno.getPrecio());
            }
        }
        for (BasicoPedidoDTO basico : dto.getBasicos()) {
            if (basico.getPrecioUnitario() != null) {
                total = total.add(basico.getPrecioUnitario());
            }
        }
        for (ProductoCocinaPedidoDTO producto : dto.getProductosCocina()) {
            if (producto.getPrecioUnitario() != null && producto.getCantidad() != null) {
                total = total.add(producto.getPrecioUnitario()
                        .multiply(BigDecimal.valueOf(producto.getCantidad())));
            }
        }
        if (dto.getPedidoDomicilioCocina() != null
                && dto.getPedidoDomicilioCocina().getTarifa() != null) {
            total = total.add(dto.getPedidoDomicilioCocina().getTarifa());
        }
        return total;
    }

    /**
     * Solo canal COCINA: verifica que cada línea de producto incluya un precio explícito.
     * Para WEB los precios se derivan del catálogo en el servicio y no se envían en el DTO.
     */
    private void validarPreciosCocina(PedidoRequestDTO dto) {
        if (dto.getPedidoCreadoDesde() != PedidoCreadoDesde.COCINA) return;
        for (ComidaPedidoDTO linea : dto.getComidas()) {
            if (linea.getPrecioUnitario() == null || linea.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "El precio unitario de cada comida es requerido para pedidos COCINA",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
        for (DesayunoPedidoDTO linea : dto.getDesayunos()) {
            if (linea.getPrecio() == null || linea.getPrecio().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "El precio de cada desayuno es requerido para pedidos COCINA",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
        for (BasicoPedidoDTO linea : dto.getBasicos()) {
            if (linea.getPrecioUnitario() == null || linea.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "El precio unitario de cada básico es requerido para pedidos COCINA",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
        for (ProductoCocinaPedidoDTO linea : dto.getProductosCocina()) {
            if (linea.getPrecioUnitario() == null || linea.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "El precio unitario de cada producto de cocina es requerido para pedidos COCINA",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
        for (ComboPedidoDTO linea : dto.getCombos()) {
            if (linea.getPrecioUnitario() == null || linea.getPrecioUnitario().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException(
                        "El precio unitario de cada combo es requerido para pedidos COCINA",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }

    /** Solo canal COCINA: verifica que cada oferta indicada en el DTO exista, esté activa, vigente y aplique al tipoPedido. */
    private void validarOfertasCocina(PedidoRequestDTO dto) {
        if (dto.getPedidoCreadoDesde() != PedidoCreadoDesde.COCINA) return;
        LocalDate hoy = LocalDate.now(Constants.ZONA_MERIDA);
        for (OfertaCocinaPedidoDTO ofertaDto : dto.getOfertas()) {
            Oferta oferta = ofertaRepository.findById(ofertaDto.getIdOferta())
                    .orElseThrow(() -> new BusinessException(
                            "La oferta #" + ofertaDto.getIdOferta() + " no existe",
                            HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION));
            if (!oferta.isActivo()) {
                throw new BusinessException(
                        "La oferta '" + oferta.getNombre() + "' no está activa",
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
            if (!oferta.estaVigente(hoy)) {
                String detalle = (oferta.getFechaFin() != null && hoy.isAfter(oferta.getFechaFin()))
                        ? " (venció el " + oferta.getFechaFin() + ")"
                        : " (inicia el " + oferta.getFechaInicio() + ")";
                throw new BusinessException(
                        "La oferta '" + oferta.getNombre() + "' no está vigente" + detalle,
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
            if (!oferta.estaDisponiblePara(dto.getTipoPedido())) {
                String restriccion = oferta.getTiposPedidoRestriccion().isEmpty()
                        ? "" : ". Solo aplica a: " + oferta.getTiposPedidoRestriccion();
                throw new BusinessException(
                        "La oferta '" + oferta.getNombre() + "' no está disponible para pedidos de tipo "
                                + dto.getTipoPedido() + restriccion,
                        HttpStatus.BAD_REQUEST, ErrorCode.VALIDACION);
            }
        }
    }
}
