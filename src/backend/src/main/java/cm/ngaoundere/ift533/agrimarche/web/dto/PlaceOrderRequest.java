package cm.ngaoundere.ift533.agrimarche.web.dto;

import jakarta.validation.constraints.NotBlank;

public record PlaceOrderRequest(
        @NotBlank(message = "le nom de l'acheteur est obligatoire") String buyerName,
        String buyerCity,
        @NotBlank(message = "le numero Mobile Money est obligatoire") String phone,
        String provider) {
}
