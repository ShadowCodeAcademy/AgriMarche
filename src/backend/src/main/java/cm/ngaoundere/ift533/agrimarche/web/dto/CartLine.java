package cm.ngaoundere.ift533.agrimarche.web.dto;

import java.math.BigDecimal;

/** Ligne de panier enrichie avec les donnees produit (lues dans MongoDB). */
public record CartLine(
        String productId,
        String name,
        String category,
        String unit,
        String packaging,
        String photo,
        String producerId,
        String producerName,
        String region,
        BigDecimal unitPrice,
        int quantity,
        int stock,
        BigDecimal lineTotal) {
}
