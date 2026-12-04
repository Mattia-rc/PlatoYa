package com.platoya.preparacion;

import java.time.Duration;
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

@Service
public class PreparacionService {

    private static final EnumSet<EstadoItem> ESTADOS_VISIBLES = EnumSet.of(EstadoItem.PENDIENTE,
            EstadoItem.EN_PREPARACION, EstadoItem.LISTO, EstadoItem.ANULADO);

    private final ItemComandaRepository items;

    public PreparacionService(ItemComandaRepository items) {
        this.items = items;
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
        List<Long> duraciones = trabajo.stream()
                .filter(item -> item.getFechaPreparacion() != null && item.getFechaListo() != null)
                .map(item -> Duration.between(item.getFechaPreparacion(), item.getFechaListo()).toMinutes())
                .toList();
        long promedio = duraciones.isEmpty() ? 0 : Math.round(duraciones.stream().mapToLong(Long::longValue).average().orElse(0));
        return new KpiPreparacionResponse(trabajo.size(), pendientes, enPreparacion, listos, anulados, promedio);
    }

    @Transactional
    public ItemPreparacionResponse cambiarEstado(Long id, EstadoPreparacion estado, String rol) {
        ItemComanda item = items.findByIdParaActualizar(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El ítem no existe."));
        validarSector(item.getDestino(), rol);
        OffsetDateTime fecha = ahora();
        if (estado == EstadoPreparacion.EN_PREPARACION) {
            item.iniciarPreparacion(fecha);
        } else {
            item.marcarListo(fecha);
        }
        return ItemPreparacionResponse.de(item);
    }

    private List<ItemComanda> buscar(Destino destino) {
        return items.findTrabajoDelSector(destino, ESTADOS_VISIBLES);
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
