package com.platoya.preparacion;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.platoya.catalogo.Destino;
import com.platoya.comandas.EstadoItem;
import com.platoya.comandas.ItemComanda;
import com.platoya.comandas.ItemComandaRepository;
import com.platoya.common.error.RecursoNoEncontradoException;
import com.platoya.cuentas.EstadoCuenta;
import com.platoya.usuarios.Usuario;
import com.platoya.usuarios.UsuarioRepository;

@Service
public class PreparacionService {

    private static final EnumSet<EstadoItem> ESTADOS_TRABAJO = EnumSet.of(EstadoItem.PENDIENTE,
            EstadoItem.EN_PREPARACION, EstadoItem.LISTO);

    private final ItemComandaRepository items;
    private final UsuarioRepository usuarios;

    public PreparacionService(ItemComandaRepository items, UsuarioRepository usuarios) {
        this.items = items;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public List<ItemPreparacionResponse> listar(Destino destino, String rol) {
        validarSector(destino, rol);
        return buscar(destino).stream().map(ItemPreparacionResponse::de).toList();
    }

    @Transactional(readOnly = true)
    public KpiPreparacionResponse resumen(Destino destino, String rol) {
        validarSector(destino, rol);
        List<ItemComanda> trabajo = buscar(destino);
        long pendientes = contar(trabajo, EstadoItem.PENDIENTE);
        long enPreparacion = contar(trabajo, EstadoItem.EN_PREPARACION);
        long listos = contar(trabajo, EstadoItem.LISTO);
        long anulados = contar(trabajo, EstadoItem.ANULADO);
        long promedio = items.tiempoPromedioPreparacionMinutos(destino.name());
        long totalOperativo = pendientes + enPreparacion + listos;
        return new KpiPreparacionResponse(totalOperativo, pendientes, enPreparacion, listos, anulados, promedio);
    }

    @Transactional
    public ItemPreparacionResponse cambiarEstado(Long id, EstadoPreparacion estado, Long usuarioId, String rol) {
        ItemComanda item = items.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El ítem no existe."));
        validarSector(item.getDestino(), rol);
        Usuario responsable = usuarios.getReferenceById(usuarioId);
        OffsetDateTime fecha = ahora();
        if (estado == EstadoPreparacion.EN_PREPARACION) {
            item.iniciarPreparacion(responsable, fecha);
        } else {
            item.marcarListo(responsable, fecha);
        }
        return ItemPreparacionResponse.de(item);
    }

    private List<ItemComanda> buscar(Destino destino) {
        return items.findTrabajoDelSector(destino, ESTADOS_TRABAJO, EstadoItem.ANULADO, EstadoCuenta.ACTIVAS);
    }

    private static long contar(List<ItemComanda> items, EstadoItem estado) {
        return items.stream().filter(item -> item.getEstado() == estado).count();
    }

    private static void validarSector(Destino destino, String rol) {
        if (!destino.name().equals(rol)) {
            throw new AccessDeniedException("El sector no coincide con el rol autenticado.");
        }
    }

    private static OffsetDateTime ahora() {
        return OffsetDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }
}
