package com.platoya.cuentas;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/cuentas")
public class CuentaController {

    private final CuentaService cuentaService;

    public CuentaController(CuentaService cuentaService) {
        this.cuentaService = cuentaService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
    public MesaResumen abrir(@Valid @RequestBody AbrirCuentaRequest request, @AuthenticationPrincipal Jwt jwt) {
        return cuentaService.abrir(request.mesaId(), idActual(jwt));
    }

    @PostMapping("/{id}/pedir")
    @PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
    public MesaResumen pedir(@PathVariable Long id) {
        return cuentaService.pedir(id);
    }

    @PostMapping("/{id}/anular")
    @PreAuthorize("hasRole('ADMIN')")
    public MesaResumen anular(@PathVariable Long id, @Valid @RequestBody AnularCuentaRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return cuentaService.anular(id, idActual(jwt), request.motivo());
    }

    private static Long idActual(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
