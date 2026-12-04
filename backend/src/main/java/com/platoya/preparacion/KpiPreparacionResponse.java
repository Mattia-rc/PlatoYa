package com.platoya.preparacion;

public record KpiPreparacionResponse(long totalItems, long pendientes, long enPreparacion, long listos,
        long anulados, long tiempoPromedioMinutos) {
}
