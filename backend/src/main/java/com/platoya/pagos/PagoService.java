package com.platoya.pagos;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.comandas.ItemComanda;
import com.platoya.comandas.ItemComandaRepository;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.Cuenta;
import com.platoya.cuentas.CuentaRepository;
import com.platoya.cuentas.EstadoCuenta;

@Service
public class PagoService {

    private static final String CUENTA_INEXISTENTE = "La cuenta no existe.";

    private final CuentaRepository cuentas;
    private final ItemComandaRepository items;
    private final PagoRepository pagos;

    public PagoService(CuentaRepository cuentas, ItemComandaRepository items, PagoRepository pagos) {
        this.cuentas = cuentas;
        this.items = items;
        this.pagos = pagos;
    }

    @Transactional(readOnly = true)
    public CuentaConsumoResponse consultar(Long cuentaId) {
        Cuenta cuenta = cuentas.findConMesaById(cuentaId)
                .orElseThrow(() -> new RecursoNoEncontradoException(CUENTA_INEXISTENTE));
        List<ItemComanda> lista = items.findByCuentaIdOrdenados(cuentaId);
        Pago pago = cuenta.getEstado() == EstadoCuenta.PAGADA
                ? pagos.findByCuentaIdConRegistradoPor(cuentaId).orElse(null)
                : null;
        return CuentaConsumoResponse.de(cuenta, lista, pago);
    }
}
