package com.platoya.seguimiento;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SeguimientoController {

    private final SeguimientoService servicio;

    public SeguimientoController(SeguimientoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/cuentas/{cuentaId}/items")
    @PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
    public List<ItemSeguimientoResponse> listar(@PathVariable Long cuentaId) {
        return servicio.listar(cuentaId);
    }

    @PostMapping("/items/{itemId}/entregar")
    @PreAuthorize("hasRole('MOZO')")
    public ItemSeguimientoResponse entregar(@PathVariable Long itemId) {
        return servicio.entregar(itemId);
    }
}
