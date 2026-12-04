package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.web.dto.DailyPrice;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Cache Redis du "prix du jour" (F5).
 *
 * <p>Cle : {@code cache:daily-price:<productId>} ; TTL 2 h. Toute modification
 * de prix invalide l'entree (write-through invalidation) : c'est le point
 * d'invalidation qui rend le cache sur.</p>
 */
@Service
public class PriceCacheService {

    private static final String PREFIX = "cache:daily-price:";
    private static final Logger log = LoggerFactory.getLogger(PriceCacheService.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final AppProperties properties;

    public PriceCacheService(StringRedisTemplate redis, ObjectMapper objectMapper, AppProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public DailyPrice dailyPrice(Product product) {
        Optional<CachedPrice> cached = read(product.getId());
        if (cached.isPresent()) {
            return new DailyPrice(product.getId(), cached.get().price(), true, cached.get().cachedAt(),
                    properties.getDailyPriceTtl().toSeconds());
        }
        CachedPrice value = new CachedPrice(product.getPrice(), Instant.now());
        write(product.getId(), value);
        return new DailyPrice(product.getId(), value.price(), false, value.cachedAt(),
                properties.getDailyPriceTtl().toSeconds());
    }

    public void invalidate(String productId) {
        redis.delete(PREFIX + productId);
    }

    /** Vide le cache apres un rechargement complet du jeu de donnees. */
    public void invalidateAll() {
        ScanOptions options = ScanOptions.scanOptions().match(PREFIX + "*").count(500).build();
        List<String> keys = new ArrayList<>();
        try (Cursor<String> cursor = redis.scan(options)) {
            cursor.forEachRemaining(keys::add);
        }
        if (!keys.isEmpty()) {
            redis.delete(keys);
        }
        log.info("Cache prix du jour vide ({} cles)", keys.size());
    }

    private Optional<CachedPrice> read(String productId) {
        String raw = redis.opsForValue().get(PREFIX + productId);
        if (raw == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(raw, CachedPrice.class));
        } catch (Exception e) {
            redis.delete(PREFIX + productId);
            return Optional.empty();
        }
    }

    private void write(String productId, CachedPrice value) {
        try {
            redis.opsForValue().set(PREFIX + productId, objectMapper.writeValueAsString(value),
                    properties.getDailyPriceTtl());
        } catch (Exception e) {
            log.warn("Ecriture du cache impossible pour {} : {}", productId, e.getMessage());
        }
    }

    public record CachedPrice(BigDecimal price, Instant cachedAt) {
    }
}
