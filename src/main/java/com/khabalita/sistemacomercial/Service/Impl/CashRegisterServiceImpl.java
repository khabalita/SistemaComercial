package com.khabalita.sistemacomercial.Service.Impl;

import com.khabalita.sistemacomercial.Entities.CashRegister;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovement;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovementOrigin;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovementType;
import com.khabalita.sistemacomercial.Entities.CashRegisterStatus;
import com.khabalita.sistemacomercial.Entities.CustomerAccountMovement;
import com.khabalita.sistemacomercial.Entities.Sale;
import com.khabalita.sistemacomercial.Entities.SalePaymentMethod;
import com.khabalita.sistemacomercial.Repositories.CashRegisterMovementRepository;
import com.khabalita.sistemacomercial.Repositories.CashRegisterRepository;
import com.khabalita.sistemacomercial.Service.ICashRegisterService;
import com.khabalita.sistemacomercial.audit.Audited;
import com.khabalita.sistemacomercial.dto.response.CashRegisterMovementResponse;
import com.khabalita.sistemacomercial.dto.response.CashRegisterSummary;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CashRegisterServiceImpl implements ICashRegisterService {

    private final CashRegisterRepository cashRegisterRepository;
    private final CashRegisterMovementRepository movementRepository;

    @Override
    @Transactional(readOnly = true)
    public void requireOpenForToday() {
        requireOpen(LocalDate.now());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CashRegisterSummary> getByDate(LocalDate date) {
        return cashRegisterRepository.findByBusinessDate(date).map(this::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CashRegisterSummary> getByMonth(YearMonth month) {
        return cashRegisterRepository.findByBusinessDateBetweenOrderByBusinessDateDesc(
                        month.atDay(1), month.atEndOfMonth())
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CashRegisterSummary> getPendingClosures() {
        return cashRegisterRepository.findByStatusOrderByBusinessDateDesc(CashRegisterStatus.OPEN)
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional
    @Audited("CASH_REGISTER_OPEN")
    public CashRegisterSummary openToday(BigDecimal openingBalance) {
        validateNonNegative(openingBalance, "El saldo inicial");
        LocalDate today = LocalDate.now();
        if (cashRegisterRepository.findByBusinessDate(today).isPresent()) {
            throw new IllegalStateException("Ya existe una caja para el día de hoy.");
        }

        CashRegister cashRegister = CashRegister.builder()
                .businessDate(today)
                .openingBalance(normalize(openingBalance))
                .openedAt(LocalDateTime.now())
                .openedBy(currentUsername())
                .status(CashRegisterStatus.OPEN)
                .build();
        return toSummary(cashRegisterRepository.save(cashRegister));
    }

    @Override
    @Transactional
    @Audited("CASH_REGISTER_MOVEMENT")
    public CashRegisterSummary addManualMovement(
            Long cashRegisterId, CashRegisterMovementType type, BigDecimal amount, String description) {
        if (type == null) {
            throw new IllegalArgumentException("Selecciona si el movimiento es un ingreso o un egreso.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("El importe debe ser mayor a cero.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("El concepto es obligatorio.");
        }

        CashRegister cashRegister = findOpenForUpdate(cashRegisterId);
        movementRepository.save(CashRegisterMovement.builder()
                .cashRegister(cashRegister)
                .movementDate(LocalDateTime.now())
                .type(type)
                .origin(CashRegisterMovementOrigin.MANUAL)
                .amount(normalize(amount))
                .description(description.trim())
                .createdBy(currentUsername())
                .build());
        return toSummary(cashRegister);
    }

    @Override
    @Transactional
    @Audited("CASH_REGISTER_CLOSE")
    public CashRegisterSummary close(Long cashRegisterId, BigDecimal countedAmount) {
        validateNonNegative(countedAmount, "El efectivo contado");
        CashRegister cashRegister = findOpenForUpdate(cashRegisterId);
        cashRegister.setClosingCount(normalize(countedAmount));
        cashRegister.setClosedAt(LocalDateTime.now());
        cashRegister.setClosedBy(currentUsername());
        cashRegister.setStatus(CashRegisterStatus.CLOSED);
        return toSummary(cashRegisterRepository.save(cashRegister));
    }

    @Override
    @Transactional
    public void registerSaleIncome(Sale sale) {
        if (sale.getPaymentMethod() != SalePaymentMethod.CASH) {
            return;
        }
        CashRegister cashRegister = requireOpen(sale.getDate().toLocalDate());
        movementRepository.save(CashRegisterMovement.builder()
                .cashRegister(cashRegister)
                .sale(sale)
                .movementDate(sale.getDate())
                .type(CashRegisterMovementType.INCOME)
                .origin(CashRegisterMovementOrigin.SALE)
                .amount(normalize(sale.getTotal()))
                .description("Venta " + sale.getNumber())
                .createdBy(currentUsername())
                .build());
    }

    @Override
    @Transactional
    public void registerAccountPaymentIncome(CustomerAccountMovement accountMovement) {
        CashRegister cashRegister = requireOpen(accountMovement.getMovementDate().toLocalDate());
        movementRepository.save(CashRegisterMovement.builder()
                .cashRegister(cashRegister)
                .accountMovement(accountMovement)
                .movementDate(accountMovement.getMovementDate())
                .type(CashRegisterMovementType.INCOME)
                .origin(CashRegisterMovementOrigin.ACCOUNT_PAYMENT)
                .amount(normalize(accountMovement.getAmount()))
                .description("Cobro de cuenta corriente: " + accountMovement.getConcept())
                .createdBy(currentUsername())
                .build());
    }

    private CashRegister requireOpen(LocalDate date) {
        CashRegister cashRegister = cashRegisterRepository.findByBusinessDate(date)
                .orElseThrow(() -> new CashRegisterNotOpenException(
                        "La caja aún no ha sido abierta para el día " + date + "."));
        if (cashRegister.getStatus() != CashRegisterStatus.OPEN) {
            throw new CashRegisterNotOpenException(
                    "La caja del día " + date + " ya está cerrada.");
        }
        return cashRegister;
    }

    private CashRegister findOpenForUpdate(Long id) {
        CashRegister cashRegister = cashRegisterRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("No se encontró la caja."));
        if (cashRegister.getStatus() != CashRegisterStatus.OPEN) {
            throw new IllegalStateException("La caja ya está cerrada y no puede modificarse.");
        }
        return cashRegister;
    }

    private CashRegisterSummary toSummary(CashRegister cashRegister) {
        List<CashRegisterMovement> movements =
                movementRepository.findByCashRegister_IdOrderByMovementDateDescIdDesc(cashRegister.getId());
        BigDecimal income = movements.stream()
                .filter(movement -> movement.getType() == CashRegisterMovementType.INCOME)
                .map(CashRegisterMovement::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expense = movements.stream()
                .filter(movement -> movement.getType() == CashRegisterMovementType.EXPENSE)
                .map(CashRegisterMovement::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expected = cashRegister.getOpeningBalance().add(income).subtract(expense);
        BigDecimal difference = cashRegister.getClosingCount() == null
                ? null : cashRegister.getClosingCount().subtract(expected);
        List<CashRegisterMovementResponse> movementResponses = movements.stream()
                .map(movement -> new CashRegisterMovementResponse(
                        movement.getId(), movement.getMovementDate(), movement.getType(), movement.getOrigin(),
                        movement.getAmount(), movement.getDescription(), movement.getCreatedBy()))
                .toList();
        return new CashRegisterSummary(
                cashRegister.getId(),
                cashRegister.getBusinessDate(),
                normalize(cashRegister.getOpeningBalance()),
                normalize(income),
                normalize(expense),
                normalize(expected),
                cashRegister.getClosingCount() == null ? null : normalize(cashRegister.getClosingCount()),
                difference == null ? null : normalize(difference),
                cashRegister.getStatus(),
                cashRegister.getOpenedAt(),
                cashRegister.getOpenedBy(),
                cashRegister.getClosedAt(),
                cashRegister.getClosedBy(),
                movementResponses);
    }

    private void validateNonNegative(BigDecimal amount, String label) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException(label + " no puede ser negativo.");
        }
    }

    private BigDecimal normalize(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "sistema" : authentication.getName();
    }
}
