package com.platoya.catalogo;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ProductoRequest(
        @NotNull(message = "La categoría es obligatoria.") Long categoriaId,
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(max = 120, message = "El nombre puede tener como máximo 120 caracteres.") String nombre,
        @NotNull(message = "El precio es obligatorio.")
        @DecimalMin(value = "0.00", message = "El precio no puede ser negativo.")
        @Digits(integer = 10, fraction = 2, message = "El precio admite hasta 10 enteros y 2 decimales.") BigDecimal precio,
        Destino destino) {
    public ProductoRequest { nombre = nombre == null ? null : nombre.strip(); }
}
