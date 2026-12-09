package com.khabalita.sistemacomercial.controller;

import com.khabalita.sistemacomercial.Entities.CashRegisterMovementType;
import com.khabalita.sistemacomercial.Entities.CashRegisterStatus;
import com.khabalita.sistemacomercial.Service.ICashRegisterService;
import com.khabalita.sistemacomercial.dto.response.CashRegisterSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@Controller
@RequestMapping("/ui/cashbox")
@RequiredArgsConstructor
public class CashRegisterViewController {

    private final ICashRegisterService cashRegisterService;

    @GetMapping
    public String index(@RequestParam(required = false) LocalDate date,
                        @RequestParam(required = false) String month,
                        Model model) {
        LocalDate selectedDate = date == null ? LocalDate.now() : date;
        YearMonth selectedMonth = parseMonth(month, selectedDate);
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("selectedMonth", selectedMonth);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("dailyRegister", cashRegisterService.getByDate(selectedDate).orElse(null));
        model.addAttribute("monthlyRegisters", cashRegisterService.getByMonth(selectedMonth));
        model.addAttribute("pendingClosures", cashRegisterService.getPendingClosures());
        return "cashbox/index";
    }

    @GetMapping("/open")
    public String openForm(@RequestParam(defaultValue = "false") boolean returnToSale,
                           Model model, RedirectAttributes ra) {
        CashRegisterSummary today = cashRegisterService.getByDate(LocalDate.now()).orElse(null);
        if (today != null) {
            if (today.status() == CashRegisterStatus.OPEN && returnToSale) {
                return "redirect:/ui/sales/new";
            }
            if (today.status() == CashRegisterStatus.OPEN) {
                return "redirect:/ui/cashbox";
            }
            ra.addFlashAttribute("error", "La caja de hoy ya fue cerrada y no puede abrirse nuevamente.");
            return "redirect:/ui/cashbox";
        }
        model.addAttribute("returnToSale", returnToSale);
        return "cashbox/open";
    }

    @PostMapping("/open")
    public String open(@RequestParam BigDecimal openingBalance,
                       @RequestParam(defaultValue = "false") boolean returnToSale,
                       Model model, RedirectAttributes ra) {
        try {
            cashRegisterService.openToday(openingBalance);
            if (returnToSale) {
                ra.addFlashAttribute("ok", "Caja abierta. Puedes continuar con la venta.");
                return "redirect:/ui/sales/new";
            }
            ra.addFlashAttribute("ok", "Caja abierta.");
            return "redirect:/ui/cashbox";
        } catch (Exception e) {
            model.addAttribute("returnToSale", returnToSale);
            model.addAttribute("openingBalance", openingBalance);
            model.addAttribute("errorMessage", friendlyMessage(e));
            return "cashbox/open";
        }
    }

    @PostMapping("/{id}/movements")
    public String addMovement(@PathVariable Long id,
                              @RequestParam CashRegisterMovementType type,
                              @RequestParam BigDecimal amount,
                              @RequestParam String description,
                              RedirectAttributes ra) {
        try {
            CashRegisterSummary updated = cashRegisterService.addManualMovement(id, type, amount, description);
            ra.addFlashAttribute("ok", "Movimiento registrado.");
            return "redirect:/ui/cashbox?date=" + updated.businessDate();
        } catch (Exception e) {
            ra.addFlashAttribute("error", friendlyMessage(e));
            return "redirect:/ui/cashbox";
        }
    }

    @PostMapping("/{id}/close")
    public String close(@PathVariable Long id,
                        @RequestParam BigDecimal countedAmount,
                        RedirectAttributes ra) {
        try {
            CashRegisterSummary closed = cashRegisterService.close(id, countedAmount);
            String differenceMessage;
            if (closed.difference() == null || closed.difference().signum() == 0) {
                differenceMessage = "El cierre coincide con el saldo esperado.";
            } else if (closed.difference().signum() > 0) {
                differenceMessage = "Sobrante: $ " + closed.difference().toPlainString() + ".";
            } else {
                differenceMessage = "Faltante: $ " + closed.difference().abs().toPlainString() + ".";
            }
            ra.addFlashAttribute("ok", "Caja cerrada. " + differenceMessage);
            return "redirect:/ui/cashbox?date=" + closed.businessDate();
        } catch (Exception e) {
            ra.addFlashAttribute("error", friendlyMessage(e));
            return "redirect:/ui/cashbox";
        }
    }

    private YearMonth parseMonth(String value, LocalDate fallbackDate) {
        if (value == null || value.isBlank()) {
            return YearMonth.from(fallbackDate);
        }
        try {
            return YearMonth.parse(value);
        } catch (DateTimeParseException ignored) {
            return YearMonth.from(fallbackDate);
        }
    }

    private String friendlyMessage(Exception e) {
        return e.getMessage() == null ? "Error al procesar la caja." : e.getMessage();
    }
}
