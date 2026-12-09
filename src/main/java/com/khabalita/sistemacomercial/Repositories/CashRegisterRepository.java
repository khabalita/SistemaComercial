package com.khabalita.sistemacomercial.Repositories;

import com.khabalita.sistemacomercial.Entities.CashRegister;
import com.khabalita.sistemacomercial.Entities.CashRegisterStatus;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CashRegisterRepository extends BaseRepository<CashRegister, Long> {

    Optional<CashRegister> findByBusinessDate(LocalDate businessDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CashRegister c where c.id = :id")
    Optional<CashRegister> findByIdForUpdate(@Param("id") Long id);

    List<CashRegister> findByBusinessDateBetweenOrderByBusinessDateDesc(
            LocalDate startDate, LocalDate endDate);

    List<CashRegister> findByStatusOrderByBusinessDateDesc(CashRegisterStatus status);
}
