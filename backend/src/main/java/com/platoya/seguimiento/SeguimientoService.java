package com.platoya.seguimiento;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.comandas.ItemComanda;
import com.platoya.comandas.ItemComandaRepository;
import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.CuentaRepository;
import com.platoya.cuentas.EstadoCuenta;

@Service
public class SeguimientoService {

    private final ItemComandaRepository items;
    private final CuentaRepository cuentas;

    public SeguimientoService(ItemComandaRepository items, CuentaRepository cuentas) {
        this.items = items;
        this.cuentas = cuentas;
    }

    @Transactional(readOnly = true)
    public List<ItemSeguimientoResponse> listar(Long cuentaId) {
        if (!cuentas.existsById(cuentaId)) {
            throw new RecursoNoEncontradoException("La cuenta no existe.");
        }
        return items.findByCuentaIdOrdenados(cuentaId).stream().map(ItemSeguimientoResponse::de).toList();
    }

    @Transactional
    public ItemSeguimientoResponse entregar(Long itemId) {
        ItemComanda item = items.findByIdParaActualizar(itemId)
                .orElseThrow(() -> new RecursoNoEncontradoException("El ítem no existe."));
        if (!EstadoCuenta.ACTIVAS.contains(item.getComanda().getCuenta().getEstado())) {
            throw new NegocioException(null, "No se pueden entregar ítems de una cuenta cerrada.");
        }
        item.entregar(OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS));
        return ItemSeguimientoResponse.de(item);
    }
}
