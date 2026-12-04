package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.service.CartService;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartLine;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CartController.class)
@Import(WebTestConfig.class)
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CartService cartService;

    private CartView sampleCart() {
        CartLine line = new CartLine("p-000001", "Igname blanche", "igname", "kg", "sac 50 kg",
                null, "prod-00001", "Awa Bello", "Adamaoua", new BigDecimal("500"), 2, 24,
                new BigDecimal("1000"));
        return new CartView("b-test", List.of(line), new BigDecimal("1000"), 2, 1799);
    }

    @Test
    void renvoieLePanierDeLAcheteur() throws Exception {
        when(cartService.view("b-test")).thenReturn(sampleCart());

        mockMvc.perform(get("/api/cart").header("X-Buyer-Id", "b-test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Igname blanche"))
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.ttlSeconds").value(1799));
    }

    @Test
    void ajouteUnProduitAuPanier() throws Exception {
        when(cartService.addItem(eq("b-test"), eq("p-000001"), eq(2))).thenReturn(sampleCart());

        mockMvc.perform(post("/api/cart/items")
                        .header("X-Buyer-Id", "b-test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"p-000001\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(1000));
    }

    @Test
    void refuseUneQuantiteInvalide() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .header("X-Buyer-Id", "b-test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"p-000001\",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"));
    }
}
