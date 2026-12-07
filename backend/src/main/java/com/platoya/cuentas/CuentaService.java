package com.platoya.cuentas;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.common.error.NegocioException;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.mesas.EstadoMesa;
import com.platoya.mesas.Mesa;
import com.platoya.mesas.MesaRepository;
import com.platoya.usuarios.UsuarioRepository;

@Service
@Transactional
public class CuentaService {

    private static final String RESTRICCION_CUENTA_ACTIVA = "uq_cuentas_mesa_activa";

    private final CuentaRepository cuentas;
    private final MesaRepository mesas;
    private final UsuarioRepository usuarios;

    public CuentaService(CuentaRepository cuentas, MesaRepository mesas, UsuarioRepository usuarios) {
        this.cuentas = cuentas;
        this.mesas = mesas;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<MesaResumen> listarMesas(boolean incluirBajas, boolean esAdmin) {
        List<Mesa> resultado = incluirBajas && esAdmin
                ? mesas.findAllByOrderByNumeroAsc()
                : mesas.findByFechaBajaIsNullOrderByNumeroAsc();
        Map<Long, Cuenta> activas = cuentas.findActivasByMesas(resultado, EstadoCuenta.ACTIVAS).stream()
                .collect(Collectors.toMap(cuenta -> cuenta.getMesa().getId(), Function.identity()));
        return resultado.stream().map(mesa -> MesaResumen.de(mesa, activas.get(mesa.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public KpiMesas resumen() {
        List<MesaResumen> resultado = listarMesas(false, false);
        long libres = resultado.stream().filter(m -> m.estado() == EstadoMesa.LIBRE).count();
        long ocupadas = resultado.stream().filter(m -> m.estado() == EstadoMesa.OCUPADA).count();
        long abiertas = resultado.stream().filter(m -> m.estadoCuenta() == EstadoCuenta.ABIERTA).count();
        long pedidas = resultado.stream().filter(m -> m.estadoCuenta() == EstadoCuenta.CUENTA_PEDIDA).count();
        int porcentaje = resultado.isEmpty() ? 0 : (int) Math.round(ocupadas * 100.0 / resultado.size());
        return new KpiMesas(resultado.size(), libres, ocupadas, abiertas, pedidas, porcentaje);
    }

    public MesaResumen abrir(Long mesaId, Long usuarioId) {
        Mesa mesa = buscarMesa(mesaId);
        if (!mesa.estaActiva()) {
            throw new NegocioException("RN-23", "No se puede abrir una cuenta en una mesa dada de baja.");
        }
        if (cuentas.existsByMesaAndEstadoIn(mesa, EstadoCuenta.ACTIVAS)) {
            throw new NegocioException("RN-01", "La mesa ya tiene una cuenta activa.");
        }
        Cuenta cuenta = Cuenta.abrir(mesa, usuarios.getReferenceById(usuarioId), ahora());
        mesa.ocupar();
        return MesaResumen.de(mesa, guardarCuenta(cuenta));
    }

    public MesaResumen pedir(Long cuentaId) {
        Cuenta cuenta = buscarCuenta(cuentaId);
        cuenta.pedir(ahora());
        return MesaResumen.de(cuenta.getMesa(), cuenta);
    }

    public MesaResumen anular(Long cuentaId, Long usuarioId, String motivo) {
        Cuenta cuenta = buscarCuenta(cuentaId);
        cuenta.validarActivaParaAnular();
        if (cuentas.tieneItemsNoAnulados(cuentaId)) {
            throw new NegocioException("RN-08", "No se puede anular una cuenta con consumos sin anular.");
        }
        cuenta.anular(usuarios.getReferenceById(usuarioId), motivo, ahora());
        return MesaResumen.de(cuenta.getMesa(), null);
    }

    public MesaResumen liberar(Long mesaId) {
        Mesa mesa = buscarMesa(mesaId);
        if (cuentas.existsByMesaAndEstadoIn(mesa, EstadoCuenta.ACTIVAS)) {
            throw new NegocioException("RN-06", "No se puede liberar una mesa con una cuenta activa.");
        }
        mesa.liberar();
        return MesaResumen.de(mesa, null);
    }

    private Cuenta guardarCuenta(Cuenta cuenta) {
        try {
            return cuentas.saveAndFlush(cuenta);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violacion
                    && RESTRICCION_CUENTA_ACTIVA.equals(violacion.getConstraintName())) {
                throw new NegocioException("RN-01", "La mesa ya tiene una cuenta activa.");
            }
            throw ex;
        }
    }

    private Mesa buscarMesa(Long id) {
        return mesas.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La mesa no existe."));
    }

    private Cuenta buscarCuenta(Long id) {
        return cuentas.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La cuenta no existe."));
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
