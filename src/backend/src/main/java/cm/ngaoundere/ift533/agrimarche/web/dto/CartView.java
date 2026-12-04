package cm.ngaoundere.ift533.agrimarche.web.dto;

import java.math.BigDecimal;
import java.util.List;

/** Panier Redis (F3) : contenu + expiration glissante de 30 minutes. */
public record CartView(
        String buyerId,
        List<CartLine> items,
        BigDecimal subtotal,
        int itemCount,
        long ttlSeconds) {

    public static CartView empty(String buyerId) {
        return new CartView(buyerId, List.of(), BigDecimal.ZERO, 0, 0);
    }
}
