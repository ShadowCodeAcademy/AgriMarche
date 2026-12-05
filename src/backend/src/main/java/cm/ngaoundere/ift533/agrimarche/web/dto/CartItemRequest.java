package cm.ngaoundere.ift533.agrimarche.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record CartItemRequest(
        @NotBlank(message = "productId est obligatoire") String productId,
        @Min(value = 1, message = "la quantite minimale est 1") int quantity) {
}
