package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.domain.Order;
import cm.ngaoundere.ift533.agrimarche.service.OrderService;
import cm.ngaoundere.ift533.agrimarche.web.dto.PlaceOrderRequest;
import cm.ngaoundere.ift533.agrimarche.web.dto.SearchResult;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /** F4 : commande multi-produits, decrement atomique des stocks. */
    @PostMapping
    public ResponseEntity<Order> place(
            @RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
            @Valid @RequestBody PlaceOrderRequest request) {
        Order order = orderService.placeOrder(buyerId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    /** Q2 : commandes d'un acheteur. */
    @GetMapping
    public SearchResult<Order> list(
            @RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
            @RequestParam(required = false) String id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        String target = (id == null || id.isBlank()) ? buyerId : id;
        Page<Order> result = orderService.ordersOf(target,
                PageRequest.of(Math.max(0, page), Math.min(Math.max(size, 1), 50)));
        return SearchResult.of(result.getContent(), result.getTotalElements(), page, size, 0);
    }

    @GetMapping("/{id}")
    public Order get(@PathVariable String id) {
        return orderService.require(id);
    }
}
