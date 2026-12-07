package com.platoya.pagos;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PagoRepository extends JpaRepository<Pago, Long> {

    @Query("select p from Pago p join fetch p.registradoPor where p.cuenta.id = :cuentaId")
    Optional<Pago> findByCuentaIdConRegistradoPor(Long cuentaId);
}
