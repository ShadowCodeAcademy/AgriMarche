package cm.ngaoundere.ift533.agrimarche.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record ReviewRequest(
        @Min(value = 1, message = "la note va de 1 a 5") @Max(value = 5, message = "la note va de 1 a 5") int rating,
        String comment,
        String buyerName) {
}
