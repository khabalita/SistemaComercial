package com.khabalita.sistemacomercial.dto.response;

import com.khabalita.sistemacomercial.Entities.CashRegisterMovementOrigin;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovementType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CashRegisterMovementResponse(
        Long id,
        LocalDateTime movementDate,
        CashRegisterMovementType type,
        CashRegisterMovementOrigin origin,
        BigDecimal amount,
        String description,
        String createdBy
) { }
