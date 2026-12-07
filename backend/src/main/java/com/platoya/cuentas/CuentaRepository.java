package com.platoya.cuentas;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.platoya.mesas.Mesa;

import jakarta.persistence.LockModeType;

public interface CuentaRepository extends JpaRepository<Cuenta, Long> {
    boolean existsByMesaAndEstadoIn(Mesa mesa, Collection<EstadoCuenta> estados);

    @Query("select c from Cuenta c join fetch c.mesa where c.mesa in :mesas and c.estado in :estados")
    List<Cuenta> findActivasByMesas(Collection<Mesa> mesas, Collection<EstadoCuenta> estados);

    @Query("select c from Cuenta c join fetch c.mesa where c.id = :id")
    Optional<Cuenta> findConMesaById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cuenta c join fetch c.mesa where c.id = :id")
    Optional<Cuenta> findByIdParaActualizar(Long id);

    @Query(value = "select exists(select 1 from items_comanda i join comandas c on c.id = i.comanda_id "
            + "where c.cuenta_id = :cuentaId and i.estado <> 'ANULADO')", nativeQuery = true)
    boolean tieneItemsNoAnulados(Long cuentaId);
}
