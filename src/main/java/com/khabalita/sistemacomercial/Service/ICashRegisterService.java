package com.khabalita.sistemacomercial.Service;

import com.khabalita.sistemacomercial.Entities.CustomerAccountMovement;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovementType;
import com.khabalita.sistemacomercial.Entities.Sale;
import com.khabalita.sistemacomercial.dto.response.CashRegisterSummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

public interface ICashRegisterService {

    void requireOpenForToday();

    Optional<CashRegisterSummary> getByDate(LocalDate date);

    List<CashRegisterSummary> getByMonth(YearMonth month);

    List<CashRegisterSummary> getPendingClosures();

    CashRegisterSummary openToday(BigDecimal openingBalance);

    CashRegisterSummary addManualMovement(
            Long cashRegisterId, CashRegisterMovementType type, BigDecimal amount, String description);

    CashRegisterSummary close(Long cashRegisterId, BigDecimal countedAmount);

    void registerSaleIncome(Sale sale);

    void registerAccountPaymentIncome(CustomerAccountMovement accountMovement);
}
