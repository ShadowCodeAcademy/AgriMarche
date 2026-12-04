package cm.ngaoundere.ift533.agrimarche.web.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record ProductRequest(
        @NotBlank String producerId,
        @NotBlank String name,
        @NotBlank String category,
        String variety,
        String unit,
        String packaging,
        String description,
        @NotNull @DecimalMin(value = "1.0", message = "le prix doit etre positif") BigDecimal price,
        @Min(value = 0, message = "le stock ne peut pas etre negatif") int stock,
        List<String> photos,
        Map<String, Object> attributes) {
}
