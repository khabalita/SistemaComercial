package com.khabalita.sistemacomercial;

import com.khabalita.sistemacomercial.Entities.CashRegister;
import com.khabalita.sistemacomercial.Entities.CashRegisterMovementType;
import com.khabalita.sistemacomercial.Entities.CashRegisterStatus;
import com.khabalita.sistemacomercial.Repositories.CashRegisterRepository;
import com.khabalita.sistemacomercial.Service.ICashRegisterService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest
@TestPropertySource(properties = "app.security.initial-admin-password=")
class WebAuthorizationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CashRegisterRepository cashRegisterRepository;

    @Autowired
    private ICashRegisterService cashRegisterService;

    private MockMvc mockMvc;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    @Test
    void anonymousUser_isRedirectedToLogin() throws Exception {
        mockMvc.perform(get("/ui/products"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void seller_cannotAccessAdminImport() throws Exception {
        mockMvc.perform(get("/ui/products/import")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/error/403"));
    }

    @Test
    void seller_canAccessSales() throws Exception {
        mockMvc.perform(get("/ui/sales")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/list"))
                .andExpect(model().attribute("currentRole", "VENDEDOR"));
    }

    @Test
    void seller_canViewCashRegister() throws Exception {
        mockMvc.perform(get("/ui/cashbox")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("cashbox/index"));
    }

    @Test
    void seller_canOpenCashRegisterForm() throws Exception {
        mockMvc.perform(get("/ui/cashbox/open")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("cashbox/open"));
    }

    @Test
    @DirtiesContext
    void saleAttemptWithoutCashRegisterOpensItAndRestoresSaleDraft() throws Exception {
        MockHttpSession session = new MockHttpSession();
        CashRegister yesterday = cashRegisterRepository.save(CashRegister.builder()
                .businessDate(LocalDate.now().minusDays(1))
                .openingBalance(new BigDecimal("100.00"))
                .openedAt(LocalDateTime.now().minusDays(1))
                .openedBy("seller")
                .status(CashRegisterStatus.OPEN)
                .build());

        mockMvc.perform(post("/ui/sales/new")
                        .session(session)
                        .param("productId", "987654")
                        .param("quantity", "2")
                        .param("lineDiscount", "5")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/cashbox/open?returnToSale=true"))
                .andExpect(request().sessionAttribute("pendingSaleAfterCashRegisterOpen",
                        org.hamcrest.Matchers.instanceOf(com.khabalita.sistemacomercial.dto.request.SaleRequestDto.class)));

        mockMvc.perform(post("/ui/cashbox/open")
                        .session(session)
                        .param("openingBalance", "100.00")
                        .param("returnToSale", "true")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/sales/new"));

        mockMvc.perform(get("/ui/sales/new")
                        .session(session)
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/form"))
                .andExpect(model().attribute("selectedProductIds", java.util.List.of(987654L)))
                .andExpect(model().attribute("quantities", java.util.List.of(2)))
                .andExpect(model().attribute("lineDiscounts", java.util.List.of(new java.math.BigDecimal("5"))));

        assertEquals(2, cashRegisterService.getPendingClosures().size());
        assertEquals(1, cashRegisterService.getByMonth(YearMonth.now()).stream()
                .filter(register -> register.businessDate().equals(LocalDate.now()))
                .count());
        cashRegisterService.addManualMovement(yesterday.getId(), CashRegisterMovementType.EXPENSE,
                new BigDecimal("15.00"), "Retiro tardío del día anterior");
        assertEquals(new BigDecimal("85.00"),
                cashRegisterService.getByDate(LocalDate.now().minusDays(1)).orElseThrow().expectedBalance());
        assertEquals(new BigDecimal("100.00"),
                cashRegisterService.getByDate(LocalDate.now()).orElseThrow().expectedBalance());
    }

    @Test
    void admin_canAccessImportAndIdentityIsExposed() throws Exception {
        mockMvc.perform(get("/ui/products/import")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("products/import"))
                .andExpect(model().attribute("currentUsername", "admin-test"))
                .andExpect(model().attribute("currentRole", "ADMIN"))
                .andExpect(model().attribute("isAdmin", true));
    }

    @Test
    void admin_canManageBusinessLogo() throws Exception {
        mockMvc.perform(get("/ui/settings")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("settings/business"))
                .andExpect(model().attribute("logoAvailable", false));
    }

    @Test
    void seller_cannotManageBusinessLogo() throws Exception {
        mockMvc.perform(get("/ui/settings")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/error/403"));
    }

    @Test
    void admin_canOpenNewProductFormWithPricingFields() throws Exception {
        mockMvc.perform(get("/ui/products/new")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("products/form"));
    }

    @Test
    void admin_canViewProductList() throws Exception {
        mockMvc.perform(get("/ui/products")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("products/list"));
    }

    @Test
    void admin_canUpdateUsdRateFromProductList() throws Exception {
        mockMvc.perform(post("/ui/products/usd-rate")
                        .param("usdRate", "1250.50")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN"))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/ui/products"));
    }

    @Test
    void admin_canOpenNewProviderFormWithDiscountField() throws Exception {
        mockMvc.perform(get("/ui/providers/new")
                        .with(SecurityMockMvcRequestPostProcessors.user("admin-test").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("providers/form"));
    }

    @Test
    void loginPage_isRendered() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"));
    }

    @Test
    void authenticatedPost_withoutCsrfToken_isRejected() throws Exception {
        mockMvc.perform(post("/ui/sales/new")
                        .with(SecurityMockMvcRequestPostProcessors.user("seller").roles("VENDEDOR")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/error/403"));
    }
}
