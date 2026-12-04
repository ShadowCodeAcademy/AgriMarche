package cm.ngaoundere.ift533.agrimarche.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Prix du jour (F5) : indique si la valeur vient du cache Redis. */
public record DailyPrice(
        String productId,
        BigDecimal price,
        boolean cached,
        Instant computedAt,
        long ttlSeconds) {
}
