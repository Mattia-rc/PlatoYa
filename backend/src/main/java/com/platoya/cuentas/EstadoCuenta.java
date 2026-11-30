package com.platoya.cuentas;

import java.util.Set;

public enum EstadoCuenta {
    ABIERTA,
    CUENTA_PEDIDA,
    PAGADA,
    ANULADA;

    public static final Set<EstadoCuenta> ACTIVAS = Set.of(ABIERTA, CUENTA_PEDIDA);
}
