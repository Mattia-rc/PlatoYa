package com.platoya.cuentas;

import java.time.OffsetDateTime;

import com.platoya.mesas.EstadoMesa;
import com.platoya.mesas.Mesa;

public record MesaResumen(Long id, Integer numero, Integer capacidad, EstadoMesa estado, OffsetDateTime fechaBaja,
        Long cuentaId, EstadoCuenta estadoCuenta) {
    public static MesaResumen de(Mesa mesa, Cuenta cuenta) {
        return new MesaResumen(mesa.getId(), mesa.getNumero(), mesa.getCapacidad(), mesa.getEstado(),
                mesa.getFechaBaja(), cuenta == null ? null : cuenta.getId(), cuenta == null ? null : cuenta.getEstado());
    }
}
