package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.domain.Order;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.repository.OrderRepository;
import cm.ngaoundere.ift533.agrimarche.web.dto.PlaceOrderRequest;
import cm.ngaoundere.ift533.agrimarche.web.error.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private CartService cartService;

    @Mock
    private BestsellerService bestsellerService;

    @Mock
    private StatsService statsService;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        AppProperties properties = new AppProperties();
        // Sans transaction : on teste le chemin "mise a jour conditionnelle + compensation",
        // qui porte la meme regle metier (stock >= quantite).
        properties.setTransactionsEnabled(false);
        orderService = new OrderService(mongoTemplate, orderRepository, cartService,
                bestsellerService, statsService, properties);
    }

    private PlaceOrderRequest request() {
        return new PlaceOrderRequest("Aïssatou Bello", "Yaoundé", "699112233", "MTN-MOMO");
    }

    private Product product(int stock) {
        Product product = new Product();
        product.setId("p-000001");
        product.setName("Igname blanche");
        product.setProducerId("prod-00001");
        product.setProducerName("Awa Bello");
        product.setCategory("igname");
        product.setUnit("kg");
        product.setPrice(new BigDecimal("500"));
        product.setStock(stock);
        product.setActive(true);
        return product;
    }

    @Test
    void refuseUneCommandeSansPanier() {
        when(cartService.quantities("b1")).thenReturn(Map.of());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> orderService.placeOrder("b1", request()));

        assertEquals("PANIER_VIDE", exception.getCode());
        verify(cartService, never()).clear(anyString());
    }

    @Test
    void creeLaCommandeEtVideLePanier() {
        when(cartService.quantities("b1")).thenReturn(Map.of("p-000001", 3));
        Product product = product(20);
        when(mongoTemplate.find(any(Query.class), eq(Product.class))).thenReturn(List.of(product));
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(Product.class))).thenReturn(product);
        when(mongoTemplate.insert(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Order order = orderService.placeOrder("b1", request());

        assertEquals("PAID", order.getStatus());
        assertEquals(new BigDecimal("3000"), order.getTotal());
        assertEquals("MTN-MOMO", order.getPayment().getProvider());
        assertEquals(1, order.getItems().size());
        assertEquals(3, order.getItems().get(0).getQuantity());
        verify(cartService).clear("b1");
        verify(statsService).orderPlaced();
        verify(bestsellerService).record(anyList());
    }

    @Test
    void refuseEtNeCreeRienQuandLeStockEstInsuffisant() {
        when(cartService.quantities("b1")).thenReturn(Map.of("p-000001", 5));
        when(mongoTemplate.find(any(Query.class), eq(Product.class))).thenReturn(List.of(product(2)));
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(Product.class))).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> orderService.placeOrder("b1", request()));

        assertEquals("STOCK_INSUFFISANT", exception.getCode());
        verify(mongoTemplate, never()).insert(any(Order.class));
        verify(cartService, never()).clear(anyString());
        verify(statsService, never()).orderPlaced();
    }

    @Test
    void appliqueLesFraisDeLivraisonOffertsAuDelaDe25000() {
        when(cartService.quantities("b1")).thenReturn(Map.of("p-000001", 60));
        Product product = product(200);
        when(mongoTemplate.find(any(Query.class), eq(Product.class))).thenReturn(List.of(product));
        when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
                any(FindAndModifyOptions.class), eq(Product.class))).thenReturn(product);
        when(mongoTemplate.insert(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Order order = orderService.placeOrder("b1", request());

        assertEquals(BigDecimal.ZERO, order.getShippingFee());
        assertEquals(new BigDecimal("30000"), order.getTotal());
    }
}
