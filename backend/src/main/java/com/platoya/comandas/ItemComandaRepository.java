package com.platoya.comandas;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.platoya.catalogo.Destino;
import com.platoya.cuentas.EstadoCuenta;

import jakarta.persistence.LockModeType;

public interface ItemComandaRepository extends JpaRepository<ItemComanda, Long> {

    @Query("select i from ItemComanda i join fetch i.comanda c join fetch c.cuenta cu join fetch cu.mesa "
            + "where i.destino = :destino and (i.estado in :estadosTrabajo "
            + "or (i.estado = :estadoAnulado and cu.estado in :cuentasActivas)) "
            + "order by c.fechaEnvio, c.id, i.id")
    List<ItemComanda> findTrabajoDelSector(Destino destino, Collection<EstadoItem> estadosTrabajo,
            EstadoItem estadoAnulado, Collection<EstadoCuenta> cuentasActivas);

    @Query(value = "select coalesce(round(avg(extract(epoch from (fecha_listo - fecha_preparacion)) / 60)), 0)::bigint "
            + "from items_comanda where destino = cast(:destino as varchar) "
            + "and fecha_preparacion is not null and fecha_listo is not null", nativeQuery = true)
    long tiempoPromedioPreparacionMinutos(String destino);

    @Query("select i from ItemComanda i join fetch i.comanda c join fetch c.cuenta cu join fetch cu.mesa "
            + "left join fetch i.preparadoPor left join fetch i.listoPor left join fetch i.entregadoPor "
            + "left join fetch i.anuladoPor where cu.id = :cuentaId order by c.fechaEnvio, c.id, i.id")
    List<ItemComanda> findByCuentaIdOrdenados(Long cuentaId);

    @Query("select i.comanda.cuenta.id from ItemComanda i where i.id = :id")
    Optional<Long> findCuentaIdById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ItemComanda i where i.id = :id")
    Optional<ItemComanda> findByIdParaActualizar(Long id);
}
