package com.platoya.catalogo;

import java.time.OffsetDateTime;

public record CategoriaResponse(Long id, String nombre, Destino destino, OffsetDateTime fechaBaja) {
    public static CategoriaResponse de(Categoria categoria) {
        return new CategoriaResponse(categoria.getId(), categoria.getNombre(), categoria.getDestino(), categoria.getFechaBaja());
    }
}
