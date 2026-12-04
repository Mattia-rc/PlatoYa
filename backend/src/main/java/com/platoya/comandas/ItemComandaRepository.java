package com.platoya.comandas;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.platoya.catalogo.Destino;

import jakarta.persistence.LockModeType;

public interface ItemComandaRepository extends JpaRepository<ItemComanda, Long> {

    @Query("select i from ItemComanda i join fetch i.comanda c join fetch c.cuenta cu join fetch cu.mesa "
            + "where i.destino = :destino and i.estado in :estados "
            + "order by c.fechaEnvio, c.numero, i.id")
    List<ItemComanda> findTrabajoDelSector(Destino destino, Collection<EstadoItem> estados);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ItemComanda i where i.id = :id")
    Optional<ItemComanda> findByIdParaActualizar(Long id);
}
