package com.platoya.seguimiento;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;
import com.platoya.comandas.ItemComandaRepository;
import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.Cuenta;
import com.platoya.cuentas.CuentaRepository;
import com.platoya.cuentas.EstadoCuenta;
import com.platoya.usuarios.Rol;
import com.platoya.usuarios.UsuarioRepository;

@Service
public class SeguimientoService {

    private static final String ITEM_INEXISTENTE = "El ítem no existe.";
    private static final EnumSet<EstadoItem> ESTADOS_SOLO_ADMIN = EnumSet.of(EstadoItem.LISTO, EstadoItem.ENTREGADO);

    private final ItemComandaRepository items;
    private final CuentaRepository cuentas;
    private final UsuarioRepository usuarios;

    public SeguimientoService(ItemComandaRepository items, CuentaRepository cuentas, UsuarioRepository usuarios) {
        this.items = items;
        this.cuentas = cuentas;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<ItemSeguimientoResponse> listar(Long cuentaId) {
        if (!cuentas.existsById(cuentaId)) {
            throw new RecursoNoEncontradoException("La cuenta no existe.");
        }
        return items.findByCuentaIdOrdenados(cuentaId).stream().map(ItemSeguimientoResponse::de).toList();
    }

    @Transactional
    public ItemSeguimientoResponse entregar(Long itemId, Long usuarioId) {
        ItemComanda item = items.findByIdParaActualizar(itemId)
                .orElseThrow(() -> new RecursoNoEncontradoException("El ítem no existe."));
        item.entregar(usuarios.getReferenceById(usuarioId), ahora());
        return ItemSeguimientoResponse.de(item);
    }

    @Transactional
    public ItemSeguimientoResponse anular(Long itemId, String motivo, Long usuarioId, String rol) {
        // La cuenta se obtiene con una proyección para no cargar el ítem antes de bloquearlo: si quedara en el
        // contexto de persistencia, findByIdParaActualizar lo devolvería sin refrescar. El orden cuenta → ítem
        // es el mismo que usará el pago de M10.
        Long cuentaId = items.findCuentaIdById(itemId)
                .orElseThrow(() -> new RecursoNoEncontradoException(ITEM_INEXISTENTE));
        Cuenta cuenta = cuentas.findByIdParaActualizar(cuentaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("La cuenta no existe."));
        ItemComanda item = items.findByIdParaActualizar(itemId)
                .orElseThrow(() -> new RecursoNoEncontradoException(ITEM_INEXISTENTE));
        if (Rol.MOZO.name().equals(rol) && ESTADOS_SOLO_ADMIN.contains(item.getEstado())) {
            throw new AccessDeniedException("Solo un administrador puede anular un ítem listo o entregado.");
        }
        if (cuenta.getEstado() == EstadoCuenta.PAGADA) {
            throw new NegocioException(null, "No se puede anular un ítem de una cuenta pagada.");
        }
        // La fecha se toma después de los bloqueos: así queda posterior a la de una transición que se confirmó
        // mientras se esperaba, y respeta ck_items_orden_fechas.
        item.anular(usuarios.getReferenceById(usuarioId), motivo, ahora());
        return ItemSeguimientoResponse.de(item);
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
