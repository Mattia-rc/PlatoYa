package com.platoya.seguimiento;

import jakarta.validation.constraints.Size;

public record AnularItemRequest(
        @Size(max = 255, message = "El motivo puede tener como máximo 255 caracteres.")
        String motivo) {
    public AnularItemRequest {
        motivo = motivo == null || motivo.isBlank() ? null : motivo.strip();
    }
}
