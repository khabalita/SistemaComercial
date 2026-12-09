package com.khabalita.sistemacomercial.Repositories;

import com.khabalita.sistemacomercial.Entities.CashRegisterMovement;

import java.util.List;

public interface CashRegisterMovementRepository
        extends BaseRepository<CashRegisterMovement, Long> {

    List<CashRegisterMovement> findByCashRegister_IdOrderByMovementDateDescIdDesc(Long cashRegisterId);
}
