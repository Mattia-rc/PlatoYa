package com.platoya.comandas;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.catalogo.Producto;
import com.platoya.catalogo.ProductoRepository;
import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.Cuenta;
import com.platoya.cuentas.CuentaRepository;
import com.platoya.usuarios.UsuarioRepository;

@Service
public class ComandaService {

    private static final String RESTRICCION_NUMERO = "uq_comandas_cuenta_numero";
    private static final String CUENTA_INEXISTENTE = "La cuenta no existe.";

    private final ComandaRepository comandas;
    private final ItemComandaRepository items;
    private final CuentaRepository cuentas;
    private final ProductoRepository productos;
    private final UsuarioRepository usuarios;

    public ComandaService(ComandaRepository comandas, ItemComandaRepository items, CuentaRepository cuentas,
            ProductoRepository productos, UsuarioRepository usuarios) {
        this.comandas = comandas;
        this.items = items;
        this.cuentas = cuentas;
        this.productos = productos;
        this.usuarios = usuarios;
    }

    @Transactional
    public ComandaResponse enviar(Long cuentaId, CrearComandaRequest request, Long mozoId) {
        // findByIdParaActualizar bloquea la cuenta y su mesa en una sola sentencia (el FOR NO KEY UPDATE del join
        // no lleva OF), igual que pedir y anular de M05. Bloquear antes la mesa por separado invertiría ese orden
        // y podría terminar en deadlock contra un pedir simultáneo.
        Cuenta cuenta = cuentas.findByIdParaActualizar(cuentaId)
                .orElseThrow(() -> new RecursoNoEncontradoException(CUENTA_INEXISTENTE));
        cuenta.registrarConsumo();

        Map<Long, Producto> disponibles = buscarDisponibles(request.items());
        int numero = comandas.maximoNumero(cuentaId) + 1;
        Comanda comanda = guardarComanda(Comanda.nueva(cuenta, usuarios.getReferenceById(mozoId), numero, ahora()));
        List<ItemComanda> guardados = items.saveAll(request.items().stream()
                .map(linea -> ItemComanda.pendiente(comanda, disponibles.get(linea.productoId()), linea.cantidad(),
                        normalizar(linea.observacion())))
                .toList());
        return ComandaResponse.de(comanda, guardados);
    }

    private Map<Long, Producto> buscarDisponibles(List<CrearItemComandaRequest> lineas) {
        Set<Long> ids = lineas.stream().map(CrearItemComandaRequest::productoId).collect(Collectors.toSet());
        Map<Long, Producto> disponibles = productos.findDisponiblesByIdIn(ids).stream()
                .collect(Collectors.toMap(Producto::getId, Function.identity()));
        if (disponibles.size() != ids.size()) {
            throw new NegocioException("RN-23",
                    "Uno o más productos ya no están disponibles. Revisá la comanda y volvé a enviarla.");
        }
        return disponibles;
    }

    private Comanda guardarComanda(Comanda comanda) {
        try {
            return comandas.saveAndFlush(comanda);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violacion
                    && RESTRICCION_NUMERO.equals(violacion.getConstraintName())) {
                throw new NegocioException(null,
                        "Se envió otra comanda a la misma cuenta al mismo tiempo. Intentá de nuevo.");
            }
            throw ex;
        }
    }

    private static String normalizar(String observacion) {
        return observacion == null || observacion.isBlank() ? null : observacion.trim();
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
