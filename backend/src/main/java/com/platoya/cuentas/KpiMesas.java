package com.platoya.cuentas;

public record KpiMesas(long totalMesas, long mesasLibres, long mesasOcupadas, long cuentasAbiertas,
        long cuentasPedidas, int ocupacionPorcentaje) {
}
