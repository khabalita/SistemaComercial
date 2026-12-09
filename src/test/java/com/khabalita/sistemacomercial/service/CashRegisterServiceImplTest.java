package com.khabalita.sistemacomercial.service;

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
import com.khabalita.sistemacomercial.Service.Impl.CashRegisterNotOpenException;
import com.khabalita.sistemacomercial.Service.Impl.CashRegisterServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CashRegisterServiceImplTest {

    @Mock CashRegisterRepository cashRegisterRepository;
    @Mock CashRegisterMovementRepository movementRepository;

    @InjectMocks CashRegisterServiceImpl service;

    @Test
    void requireOpenForTodayRejectsSalesWhenTheDailyRegisterIsMissing() {
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now())).thenReturn(Optional.empty());

        assertThrows(CashRegisterNotOpenException.class, service::requireOpenForToday);
    }

    @Test
    void openTodayStoresOpeningBalanceAndStartsWithThatExpectedBalance() {
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now())).thenReturn(Optional.empty());
        when(cashRegisterRepository.save(any(CashRegister.class))).thenAnswer(invocation -> {
            CashRegister register = invocation.getArgument(0);
            register.setId(7L);
            return register;
        });
        when(movementRepository.findByCashRegister_IdOrderByMovementDateDescIdDesc(7L))
                .thenReturn(List.of());

        var result = service.openToday(new BigDecimal("125.50"));

        assertEquals(CashRegisterStatus.OPEN, result.status());
        assertEquals(new BigDecimal("125.50"), result.openingBalance());
        assertEquals(new BigDecimal("125.50"), result.expectedBalance());
    }

    @Test
    void closeCalculatesExpectedBalanceAndCountedDifference() {
        CashRegister register = openRegister(4L, new BigDecimal("100.00"));
        when(cashRegisterRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(register));
        when(cashRegisterRepository.save(any(CashRegister.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(movementRepository.findByCashRegister_IdOrderByMovementDateDescIdDesc(4L))
                .thenReturn(List.of(
                        movement(register, CashRegisterMovementType.INCOME, "20.00"),
                        movement(register, CashRegisterMovementType.EXPENSE, "5.00")));

        var result = service.close(4L, new BigDecimal("120.00"));

        assertEquals(CashRegisterStatus.CLOSED, result.status());
        assertEquals(new BigDecimal("115.00"), result.expectedBalance());
        assertEquals(new BigDecimal("120.00"), result.closingCount());
        assertEquals(new BigDecimal("5.00"), result.difference());
    }

    @Test
    void manualMovementCanBeAddedToAnOlderStillOpenRegister() {
        CashRegister oldRegister = openRegister(9L, new BigDecimal("50.00"));
        when(cashRegisterRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(oldRegister));
        when(movementRepository.save(any(CashRegisterMovement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(movementRepository.findByCashRegister_IdOrderByMovementDateDescIdDesc(9L))
                .thenReturn(List.of());

        service.addManualMovement(9L, CashRegisterMovementType.EXPENSE,
                new BigDecimal("10.00"), "Retiro de efectivo");

        ArgumentCaptor<CashRegisterMovement> captor = ArgumentCaptor.forClass(CashRegisterMovement.class);
        verify(movementRepository).save(captor.capture());
        assertEquals(oldRegister, captor.getValue().getCashRegister());
        assertEquals(CashRegisterMovementOrigin.MANUAL, captor.getValue().getOrigin());
        assertEquals(CashRegisterMovementType.EXPENSE, captor.getValue().getType());
        assertEquals("Retiro de efectivo", captor.getValue().getDescription());
    }

    @Test
    void cashSaleIsRegisteredAsIncome() {
        CashRegister today = openRegister(12L, new BigDecimal("20.00"));
        today.setBusinessDate(LocalDate.now());
        Sale sale = Sale.builder()
                .number("V-00012")
                .date(LocalDateTime.now())
                .paymentMethod(SalePaymentMethod.CASH)
                .total(new BigDecimal("450.00"))
                .build();
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now())).thenReturn(Optional.of(today));
        when(movementRepository.save(any(CashRegisterMovement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.registerSaleIncome(sale);

        ArgumentCaptor<CashRegisterMovement> captor = ArgumentCaptor.forClass(CashRegisterMovement.class);
        verify(movementRepository).save(captor.capture());
        assertEquals(today, captor.getValue().getCashRegister());
        assertEquals(sale, captor.getValue().getSale());
        assertEquals(CashRegisterMovementOrigin.SALE, captor.getValue().getOrigin());
        assertEquals(CashRegisterMovementType.INCOME, captor.getValue().getType());
        assertEquals(new BigDecimal("450.00"), captor.getValue().getAmount());
    }

    @Test
    void currentAccountSaleIsNotCashIncome() {
        Sale sale = Sale.builder()
                .date(LocalDateTime.now())
                .paymentMethod(SalePaymentMethod.CURRENT_ACCOUNT)
                .total(new BigDecimal("450.00"))
                .build();

        service.registerSaleIncome(sale);

        verifyNoInteractions(cashRegisterRepository, movementRepository);
    }

    @Test
    void accountPaymentIsRegisteredAsIncomeForThePaymentDate() {
        CashRegister today = openRegister(13L, BigDecimal.ZERO);
        today.setBusinessDate(LocalDate.now());
        CustomerAccountMovement payment = CustomerAccountMovement.builder()
                .movementDate(LocalDateTime.now())
                .amount(new BigDecimal("250.00"))
                .concept("Abono")
                .build();
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now())).thenReturn(Optional.of(today));
        when(movementRepository.save(any(CashRegisterMovement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.registerAccountPaymentIncome(payment);

        ArgumentCaptor<CashRegisterMovement> captor = ArgumentCaptor.forClass(CashRegisterMovement.class);
        verify(movementRepository).save(captor.capture());
        assertEquals(payment, captor.getValue().getAccountMovement());
        assertEquals(CashRegisterMovementOrigin.ACCOUNT_PAYMENT, captor.getValue().getOrigin());
        assertEquals(CashRegisterMovementType.INCOME, captor.getValue().getType());
        assertEquals(new BigDecimal("250.00"), captor.getValue().getAmount());
    }

    @Test
    void accountPaymentIsRejectedWhenItsDailyRegisterIsNotOpen() {
        CustomerAccountMovement payment = CustomerAccountMovement.builder()
                .movementDate(LocalDateTime.now())
                .amount(new BigDecimal("250.00"))
                .concept("Abono")
                .build();
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now())).thenReturn(Optional.empty());

        assertThrows(CashRegisterNotOpenException.class,
                () -> service.registerAccountPaymentIncome(payment));

        verifyNoInteractions(movementRepository);
    }

    @Test
    void closedCashRegisterCannotReceiveManualMovements() {
        CashRegister closed = openRegister(14L, BigDecimal.ZERO);
        closed.setStatus(CashRegisterStatus.CLOSED);
        when(cashRegisterRepository.findByIdForUpdate(14L)).thenReturn(Optional.of(closed));

        assertThrows(IllegalStateException.class, () -> service.addManualMovement(
                14L, CashRegisterMovementType.EXPENSE, BigDecimal.ONE, "Ajuste"));

        verifyNoInteractions(movementRepository);
    }

    @Test
    void openingTwiceForTheSameDateIsRejected() {
        when(cashRegisterRepository.findByBusinessDate(LocalDate.now()))
                .thenReturn(Optional.of(openRegister(15L, BigDecimal.ZERO)));

        assertThrows(IllegalStateException.class, () -> service.openToday(BigDecimal.ZERO));

        verify(cashRegisterRepository, org.mockito.Mockito.never()).save(any(CashRegister.class));
    }

    private CashRegister openRegister(Long id, BigDecimal openingBalance) {
        CashRegister register = CashRegister.builder()
                .businessDate(LocalDate.now().minusDays(1))
                .openingBalance(openingBalance)
                .openedAt(LocalDateTime.now().minusDays(1))
                .openedBy("usuario")
                .status(CashRegisterStatus.OPEN)
                .build();
        register.setId(id);
        return register;
    }

    private CashRegisterMovement movement(
            CashRegister register, CashRegisterMovementType type, String amount) {
        return CashRegisterMovement.builder()
                .cashRegister(register)
                .movementDate(LocalDateTime.now())
                .type(type)
                .origin(CashRegisterMovementOrigin.MANUAL)
                .amount(new BigDecimal(amount))
                .description("Prueba")
                .createdBy("usuario")
                .build();
    }
}
