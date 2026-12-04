package com.platoya.preparacion;

import jakarta.validation.constraints.NotNull;

public record CambiarEstadoPreparacionRequest(
        @NotNull(message = "El estado es obligatorio.") EstadoPreparacion estado) {
}
