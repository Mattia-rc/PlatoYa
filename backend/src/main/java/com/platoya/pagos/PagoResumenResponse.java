package com.platoya.pagos;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PagoResumenResponse(BigDecimal monto, MedioPago medioPago, OffsetDateTime fechaPago,
        String registradoPorNombre) {

    public static PagoResumenResponse de(Pago pago) {
        return new PagoResumenResponse(pago.getMonto(), pago.getMedioPago(), pago.getFechaPago(),
                pago.getRegistradoPor().getNombre());
    }
}
