package com.platoya.pagos;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PagoController {

    private final PagoService servicio;

    public PagoController(PagoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/cuentas/{cuentaId}/consumo")
    @PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
    public CuentaConsumoResponse consultar(@PathVariable Long cuentaId) {
        return servicio.consultar(cuentaId);
    }
}
