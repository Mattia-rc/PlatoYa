package com.platoya.pagos;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record RegistrarPagoRequest(
        @NotNull(message = "El medio de pago es obligatorio.")
        MedioPago medioPago,

        @NotNull(message = "El monto es obligatorio.")
        @DecimalMin(value = "0.00", message = "El monto no puede ser negativo.")
        @Digits(integer = 10, fraction = 2, message = "El monto puede tener hasta 10 enteros y 2 decimales.")
        BigDecimal monto) {
}
