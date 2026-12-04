package cm.ngaoundere.ift533.agrimarche.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Compteurs journaliers Redis : paniers crees et commandes issues d'un panier.
 * Ils alimentent le taux de conversion panier vers commande (E6).
 */
@Service
public class StatsService {

    public static final String CARTS_PREFIX = "stats:carts:";
    public static final String ORDERS_PREFIX = "stats:orders:";
    private static final Duration RETENTION = Duration.ofDays(120);

    private final StringRedisTemplate redis;

    public StatsService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void cartCreated() {
        increment(CARTS_PREFIX);
    }

    public void orderPlaced() {
        increment(ORDERS_PREFIX);
    }

    public long cartsOn(LocalDate day) {
        return value(CARTS_PREFIX, day);
    }

    public long ordersOn(LocalDate day) {
        return value(ORDERS_PREFIX, day);
    }

    public LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    private void increment(String prefix) {
        String key = prefix + today();
        redis.opsForValue().increment(key);
        redis.expire(key, RETENTION);
    }

    private long value(String prefix, LocalDate day) {
        String raw = redis.opsForValue().get(prefix + day);
        if (raw == null) {
            return 0;
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
