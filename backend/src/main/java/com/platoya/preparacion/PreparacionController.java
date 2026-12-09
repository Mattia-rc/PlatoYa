package com.platoya.preparacion;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.platoya.auth.AuthService;
import com.platoya.catalogo.Destino;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/preparacion")
@PreAuthorize("hasAnyRole('COCINA', 'BARRA')")
public class PreparacionController {

    private final PreparacionService servicio;

    public PreparacionController(PreparacionService servicio) {
        this.servicio = servicio;
    }

    @GetMapping("/items")
    public List<ItemPreparacionResponse> listar(@RequestParam Destino destino, @AuthenticationPrincipal Jwt jwt) {
        return servicio.listar(destino, rol(jwt));
    }

    @GetMapping("/resumen")
    public KpiPreparacionResponse resumen(@RequestParam Destino destino, @AuthenticationPrincipal Jwt jwt) {
        return servicio.resumen(destino, rol(jwt));
    }

    @PatchMapping("/items/{id}/estado")
    public ItemPreparacionResponse cambiarEstado(@PathVariable Long id,
            @Valid @RequestBody CambiarEstadoPreparacionRequest request, @AuthenticationPrincipal Jwt jwt) {
        return servicio.cambiarEstado(id, request.estado(), Long.valueOf(jwt.getSubject()), rol(jwt));
    }

    private static String rol(Jwt jwt) {
        return jwt.getClaimAsString(AuthService.CLAIM_ROL);
    }
}
