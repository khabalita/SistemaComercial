package com.khabalita.sistemacomercial.dto.response;

import com.khabalita.sistemacomercial.Entities.CashRegisterStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record CashRegisterSummary(
        Long id,
        LocalDate businessDate,
        BigDecimal openingBalance,
        BigDecimal incomeTotal,
        BigDecimal expenseTotal,
        BigDecimal expectedBalance,
        BigDecimal closingCount,
        BigDecimal difference,
        CashRegisterStatus status,
        LocalDateTime openedAt,
        String openedBy,
        LocalDateTime closedAt,
        String closedBy,
        List<CashRegisterMovementResponse> movements
) { }
