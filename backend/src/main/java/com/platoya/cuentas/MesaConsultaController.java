package com.platoya.cuentas;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.platoya.auth.AuthService;

@RestController
@RequestMapping("/mesas")
@PreAuthorize("hasAnyRole('MOZO', 'ADMIN')")
public class MesaConsultaController {

    private final CuentaService cuentaService;

    public MesaConsultaController(CuentaService cuentaService) {
        this.cuentaService = cuentaService;
    }

    @GetMapping
    public List<MesaResumen> listar(@RequestParam(defaultValue = "false") boolean incluirBajas,
            @AuthenticationPrincipal Jwt jwt) {
        return cuentaService.listarMesas(incluirBajas, "ADMIN".equals(jwt.getClaimAsString(AuthService.CLAIM_ROL)));
    }

    @GetMapping("/resumen")
    public KpiMesas resumen() {
        return cuentaService.resumen();
    }

    @PostMapping("/{id}/liberar")
    public MesaResumen liberar(@PathVariable Long id) {
        return cuentaService.liberar(id);
    }
}
