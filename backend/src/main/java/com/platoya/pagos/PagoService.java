package com.platoya.pagos;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.comandas.ItemComanda;
import com.platoya.comandas.ItemComandaRepository;
import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.Cuenta;
import com.platoya.cuentas.CuentaRepository;
import com.platoya.cuentas.EstadoCuenta;
import com.platoya.usuarios.UsuarioRepository;

@Service
public class PagoService {

    private static final String RESTRICCION_PAGO_UNICO = "uq_pagos_cuenta";
    private static final String CUENTA_INEXISTENTE = "La cuenta no existe.";
    private static final String PAGO_EXISTENTE = "La cuenta ya tiene un pago registrado.";

    private final CuentaRepository cuentas;
    private final ItemComandaRepository items;
    private final PagoRepository pagos;
    private final UsuarioRepository usuarios;

    public PagoService(CuentaRepository cuentas, ItemComandaRepository items, PagoRepository pagos,
            UsuarioRepository usuarios) {
        this.cuentas = cuentas;
        this.items = items;
        this.pagos = pagos;
        this.usuarios = usuarios;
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

    @Transactional
    public CuentaConsumoResponse registrar(Long cuentaId, RegistrarPagoRequest request, Long usuarioId) {
        // Nada se carga antes del bloqueo: una cuenta o un ítem ya presentes en el contexto de persistencia
        // volverían sin refrescar. La fecha se toma justo después, como en las anulaciones de PYA-012.
        Cuenta cuenta = cuentas.findByIdParaActualizar(cuentaId)
                .orElseThrow(() -> new RecursoNoEncontradoException(CUENTA_INEXISTENTE));
        OffsetDateTime fecha = ahora();
        cuenta.pagar(fecha);

        // Los ítems no se bloquean: enviar una comanda y anular un ítem toman antes esta cuenta, y comenzar,
        // marcar listo o entregar nunca sacan un ítem de ENTREGADO o ANULADO. Lo que se lee acá en estado final
        // sigue así hasta el commit; una entrega sin confirmar se ve LISTO y el pago responde RN-25.
        List<ItemComanda> lista = items.findByCuentaIdOrdenados(cuentaId);
        if (!Consumo.tieneCobrables(lista)) {
            throw new NegocioException(null, "La cuenta no tiene consumos para cobrar. Si corresponde, anulala.");
        }
        int pendientes = Consumo.pendientes(lista);
        if (pendientes > 0) {
            throw new NegocioException("RN-25", "No se puede registrar el pago: "
                    + (pendientes == 1 ? "queda 1 ítem" : "quedan " + pendientes + " ítems")
                    + " sin entregar ni anular.");
        }
        BigDecimal total = Consumo.total(lista);
        if (request.monto().compareTo(total) != 0) {
            throw new NegocioException("RN-26",
                    "El monto no coincide con el total actual de la cuenta. Revisá el total y volvé a confirmar.");
        }
        Pago pago = guardarPago(Pago.registrar(cuenta, usuarios.getReferenceById(usuarioId), total,
                request.medioPago(), fecha));
        return CuentaConsumoResponse.de(cuenta, lista, pago);
    }

    private Pago guardarPago(Pago pago) {
        try {
            return pagos.saveAndFlush(pago);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violacion
                    && RESTRICCION_PAGO_UNICO.equals(violacion.getConstraintName())) {
                throw new NegocioException("RN-26", PAGO_EXISTENTE);
            }
            throw ex;
        }
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
