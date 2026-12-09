package com.khabalita.sistemacomercial.controller;

import com.khabalita.sistemacomercial.Entities.SalePaymentMethod;
import com.khabalita.sistemacomercial.Service.Impl.CashRegisterNotOpenException;
import com.khabalita.sistemacomercial.Service.ICustomerService;
import com.khabalita.sistemacomercial.Service.IProductService;
import com.khabalita.sistemacomercial.Service.ISaleService;
import com.khabalita.sistemacomercial.dto.request.ItemRequestDto;
import com.khabalita.sistemacomercial.dto.request.SaleRequestDto;
import com.khabalita.sistemacomercial.dto.response.SaleResponseDto;
import com.khabalita.sistemacomercial.dto.response.ProductResponseDto;
import com.khabalita.sistemacomercial.dto.response.CustomerResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import jakarta.servlet.http.HttpSession;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Controller
@RequestMapping("/ui/sales")
@RequiredArgsConstructor
public class SaleViewController {

    private static final int PAGE_SIZE = 50;
    private static final String PENDING_SALE_SESSION_KEY = "pendingSaleAfterCashRegisterOpen";

    private final ISaleService saleService;
    private final ICustomerService customerService;
    private final IProductService productService;

    @GetMapping
    public String list(@RequestParam(required = false) String customer,
                       @RequestParam(required = false) String product,
                       @RequestParam(defaultValue = "0") int page,
                       Model model) {
        var salesPage = saleService.getSalesPage(customer, product,
                PageRequest.of(Math.max(page, 0), PAGE_SIZE,
                        Sort.by(Sort.Direction.DESC, "date").and(Sort.by(Sort.Direction.DESC, "id"))));
        model.addAttribute("sales", salesPage.getContent());
        model.addAttribute("page", salesPage);
        model.addAttribute("customer", customer);
        model.addAttribute("product", product);
        return "sales/list";
    }

    @GetMapping("/new")
    public String newForm(Model model, HttpSession session) {
        model.addAttribute("lineCount", 1);
        model.addAttribute("paymentMethod", SalePaymentMethod.CASH);
        Object pendingSale = session.getAttribute(PENDING_SALE_SESSION_KEY);
        if (pendingSale instanceof SaleRequestDto draft) {
            session.removeAttribute(PENDING_SALE_SESSION_KEY);
            restoreDraft(draft, model);
        }
        return "sales/form";
    }

    @GetMapping("/products/search")
    @ResponseBody
    public List<ProductResponseDto> searchProducts(@RequestParam String query) {
        return productService.searchProductsForPriceCheck(query);
    }

    @GetMapping("/products/{id}")
    @ResponseBody
    public ProductResponseDto product(@PathVariable Long id) {
        return productService.getProductById(id);
    }

    @GetMapping("/customers/search")
    @ResponseBody
    public List<CustomerResponseDto> searchCustomers(@RequestParam String query) {
        return customerService.getCustomersPage(query,
                PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "name"))).getContent();
    }

    @PostMapping("/new")
    public String create(@RequestParam(required = false) Long customerId,
                         @RequestParam(required = false) String notes,
                          @RequestParam("productId") List<Long> productIds,
                           @RequestParam("quantity") List<Integer> quantities,
                           @RequestParam(value = "lineDiscount", required = false) List<BigDecimal> discounts,
                            @RequestParam(value = "generalDiscountPercent", required = false) BigDecimal generalDiscountPercent,
                            @RequestParam(defaultValue = "CASH") SalePaymentMethod paymentMethod,
                            RedirectAttributes ra, Model model, HttpSession session) {
        SaleRequestDto dto = null;
        try {
            dto = buildRequest(customerId, notes, productIds, quantities, discounts,
                    generalDiscountPercent, paymentMethod);
            SaleResponseDto created = saleService.createSale(dto);
            ra.addFlashAttribute("ok", "Venta " + created.number() + " creada.");
            return "redirect:/ui/sales/" + created.id();
        } catch (CashRegisterNotOpenException e) {
            if (dto != null) {
                session.setAttribute(PENDING_SALE_SESSION_KEY, dto);
            }
            ra.addFlashAttribute("error", "La caja aún no ha sido abierta. Ábrela para continuar con la venta.");
            return "redirect:/ui/cashbox/open?returnToSale=true";
        } catch (Exception e) {
            model.addAttribute("lineCount", productIds.size());
            model.addAttribute("customerId", customerId);
            if (customerId != null) {
                try {
                    model.addAttribute("customerName", customerService.getCustomerById(customerId).name());
                } catch (Exception ignored) {
                    model.addAttribute("customerName", "");
                }
            }
            model.addAttribute("notes", notes);
            model.addAttribute("selectedProductIds", productIds);
            model.addAttribute("selectedProductLabels", productIds.stream().map(id -> {
                if (id == null) return "";
                try {
                    ProductResponseDto product = productService.getProductById(id);
                    return product.internalCode() + " - " + product.name();
                } catch (Exception ignored) {
                    return "";
                }
            }).toList());
            model.addAttribute("quantities", quantities);
            model.addAttribute("lineDiscounts", discounts == null ? new ArrayList<>() : discounts);
            model.addAttribute("generalDiscountPercent", generalDiscountPercent);
            model.addAttribute("paymentMethod", paymentMethod);
            model.addAttribute("errorMessage", friendlyMessage(e));
            return "sales/form";
        }
    }

    private void restoreDraft(SaleRequestDto draft, Model model) {
        model.addAttribute("lineCount", Math.max(draft.items().size(), 1));
        model.addAttribute("paymentMethod", draft.paymentMethod());
        model.addAttribute("customerId", draft.customerId());
        model.addAttribute("notes", draft.notes());
        model.addAttribute("generalDiscountPercent", draft.generalDiscountPercent());
        model.addAttribute("selectedProductIds", draft.items().stream()
                .map(item -> item.productId()).toList());
        model.addAttribute("quantities", draft.items().stream()
                .map(item -> item.quantity()).toList());
        model.addAttribute("lineDiscounts", draft.items().stream()
                .map(item -> item.lineDiscount()).toList());
        model.addAttribute("selectedProductLabels", draft.items().stream()
                .map(item -> {
                    try {
                        ProductResponseDto product = productService.getProductById(item.productId());
                        return product.internalCode() + " - " + product.name();
                    } catch (Exception ignored) {
                        return "";
                    }
                }).toList());
        if (draft.customerId() != null) {
            try {
                model.addAttribute("customerName", customerService.getCustomerById(draft.customerId()).name());
            } catch (Exception ignored) {
                model.addAttribute("customerName", "");
            }
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("sale", saleService.getSaleById(id));
            return "sales/detail";
        } catch (Exception e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/ui/sales";
        }
    }

    @GetMapping("/{id}/print")
    public String print(@PathVariable Long id, Model model, RedirectAttributes ra) {
        try {
            model.addAttribute("sale", saleService.getSaleById(id));
            return "sales/print";
        } catch (Exception e) {
            ra.addFlashAttribute("error", friendlyMessage(e));
            return "redirect:/ui/sales";
        }
    }

    private SaleRequestDto buildRequest(Long customerId, String notes,
                                          List<Long> productIds, List<Integer> quantities,
                                          List<BigDecimal> discounts,
                                          BigDecimal generalDiscountPercent,
                                          SalePaymentMethod paymentMethod) {
        List<ItemRequestDto> items = new ArrayList<>();
        for (int i = 0; i < productIds.size(); i++) {
            Long pid = productIds.get(i);
            Integer qty = quantities.get(i);
            if (pid == null || qty == null || qty <= 0) continue;
            BigDecimal disc = (discounts != null && i < discounts.size() && discounts.get(i) != null)
                    ? discounts.get(i) : BigDecimal.ZERO;
            items.add(ItemRequestDto.builder()
                    .productId(pid)
                    .quantity(qty)
                    .lineDiscount(disc)
                    .build());
        }
        return SaleRequestDto.builder()
                .customerId(customerId)
                .paymentMethod(paymentMethod)
                .notes(notes)
                .generalDiscountPercent(generalDiscountPercent)
                .items(items)
                .build();
    }

    private String friendlyMessage(Exception e) {
        return e.getMessage() == null ? "Error desconocido" : e.getMessage();
    }
}
