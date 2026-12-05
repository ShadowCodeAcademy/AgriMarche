package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.service.CartService;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartItemRequest;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartView;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartView view(@RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId) {
        return cartService.view(buyerId);
    }

    @PostMapping("/items")
    public CartView addItem(@RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
                            @Valid @RequestBody CartItemRequest request) {
        return cartService.addItem(buyerId, request.productId(), request.quantity());
    }

    @PutMapping("/items/{productId}")
    public CartView setQuantity(@RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
                                @PathVariable String productId,
                                @RequestParam int quantity) {
        return cartService.setQuantity(buyerId, productId, quantity);
    }

    @DeleteMapping("/items/{productId}")
    public CartView removeItem(@RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
                               @PathVariable String productId) {
        return cartService.removeItem(buyerId, productId);
    }

    @DeleteMapping
    public CartView clear(@RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId) {
        cartService.clear(buyerId);
        return CartView.empty(buyerId);
    }
}
