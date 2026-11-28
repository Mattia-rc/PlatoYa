package com.platoya.cuentas;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnularCuentaRequest(
        @NotBlank(message = "El motivo es obligatorio.")
        @Size(max = 255, message = "El motivo puede tener como máximo 255 caracteres.")
        String motivo) {
    public AnularCuentaRequest {
        motivo = motivo == null ? null : motivo.strip();
    }
}
