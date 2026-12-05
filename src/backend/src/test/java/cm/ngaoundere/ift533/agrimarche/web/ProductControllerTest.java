package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.service.BestsellerService;
import cm.ngaoundere.ift533.agrimarche.service.CatalogService;
import cm.ngaoundere.ift533.agrimarche.service.ReviewService;
import cm.ngaoundere.ift533.agrimarche.web.dto.DailyPrice;
import cm.ngaoundere.ift533.agrimarche.web.dto.SearchResult;
import cm.ngaoundere.ift533.agrimarche.web.error.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ProductController.class)
@Import(WebTestConfig.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CatalogService catalogService;

    @MockBean
    private ReviewService reviewService;

    @MockBean
    private BestsellerService bestsellerService;

    private Product sampleProduct() {
        Product product = new Product();
        product.setId("p-000001");
        product.setName("Igname blanche");
        product.setCategory("igname");
        product.setUnit("kg");
        product.setPrice(new BigDecimal("500"));
        product.setStock(24);
        product.setRegion("Adamaoua");
        product.setActive(true);
        return product;
    }

    @Test
    void exposeLaRechercheFiltree() throws Exception {
        when(catalogService.search(eq("igname"), any(), any(), any(), any(), any(), eq("price_asc"), eq(0), eq(20)))
                .thenReturn(SearchResult.of(List.of(sampleProduct()), 1, 0, 20, 4));

        mockMvc.perform(get("/api/products").param("q", "igname").param("sort", "price_asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Igname blanche"))
                .andExpect(jsonPath("$.items[0].price").value(500));
    }

    @Test
    void exposeLePrixDuJourEtSonEtatDeCache() throws Exception {
        when(catalogService.dailyPrice("p-000001"))
                .thenReturn(new DailyPrice("p-000001", new BigDecimal("500"), true, Instant.now(), 7200));

        mockMvc.perform(get("/api/products/p-000001/daily-price"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cached").value(true))
                .andExpect(jsonPath("$.ttlSeconds").value(7200));
    }

    @Test
    void renvoie404PourUnProduitInconnu() throws Exception {
        when(catalogService.require("inconnu")).thenThrow(new NotFoundException("Produit introuvable : inconnu"));

        mockMvc.perform(get("/api/products/inconnu"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INTROUVABLE"));
    }

    @Test
    void exposeLesProduitsEnStockFaible() throws Exception {
        when(catalogService.lowStock(5)).thenReturn(List.of(sampleProduct()));

        mockMvc.perform(get("/api/products/low-stock").param("threshold", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stock").value(24));
    }
}
