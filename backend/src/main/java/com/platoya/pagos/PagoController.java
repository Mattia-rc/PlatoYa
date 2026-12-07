package com.platoya.pagos;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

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

    @PostMapping("/cuentas/{cuentaId}/pago")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public CuentaConsumoResponse registrar(@PathVariable Long cuentaId,
            @Valid @RequestBody RegistrarPagoRequest request, @AuthenticationPrincipal Jwt jwt) {
        return servicio.registrar(cuentaId, request, idActual(jwt));
    }

    private static Long idActual(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
