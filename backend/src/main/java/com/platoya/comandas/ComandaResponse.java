package com.platoya.comandas;

import java.time.OffsetDateTime;
import java.util.List;

import com.platoya.cuentas.EstadoCuenta;

public record ComandaResponse(Long id, Long cuentaId, EstadoCuenta estadoCuenta, Integer numero,
        OffsetDateTime fechaEnvio, List<ItemComandaResponse> items) {
    public static ComandaResponse de(Comanda comanda, List<ItemComanda> items) {
        return new ComandaResponse(comanda.getId(), comanda.getCuenta().getId(), comanda.getCuenta().getEstado(),
                comanda.getNumero(), comanda.getFechaEnvio(), items.stream().map(ItemComandaResponse::de).toList());
    }
}
