package com.platoya.catalogo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CategoriaRequest(
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(max = 80, message = "El nombre puede tener como máximo 80 caracteres.") String nombre,
        @NotNull(message = "El destino es obligatorio.") Destino destino) {
    public CategoriaRequest { nombre = nombre == null ? null : nombre.strip(); }
}
