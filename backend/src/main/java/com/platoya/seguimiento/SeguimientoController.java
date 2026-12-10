package com.platoya.seguimiento;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.platoya.auth.AuthService;

import jakarta.validation.Valid;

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
    public ItemSeguimientoResponse entregar(@PathVariable Long itemId, @AuthenticationPrincipal Jwt jwt) {
        return servicio.entregar(itemId, idActual(jwt));
    }

    @PostMapping("/items/{itemId}/anular")
    @PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
    public ItemSeguimientoResponse anular(@PathVariable Long itemId, @Valid @RequestBody AnularItemRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return servicio.anular(itemId, request.motivo(), idActual(jwt), rol(jwt));
    }

    private static Long idActual(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }

    private static String rol(Jwt jwt) {
        return jwt.getClaimAsString(AuthService.CLAIM_ROL);
    }
}
