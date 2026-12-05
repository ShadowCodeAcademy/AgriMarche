package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartLine;
import cm.ngaoundere.ift533.agrimarche.web.dto.CartView;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Panier dans Redis (F3).
 *
 * <p>Structure : un hash par acheteur, {@code cart:<buyerId>}, champ =
 * identifiant produit, valeur = quantite. Le TTL de 30 minutes est repousse a
 * chaque modification : un panier inactif disparait tout seul. Le document
 * commande n'est cree qu'au paiement ; le panier n'est donc jamais un document
 * MongoDB en cours d'edition.</p>
 */
@Service
public class CartService {

    private static final String CART_PREFIX = "cart:";

    private final StringRedisTemplate redis;
    private final MongoTemplate mongoTemplate;
    private final CatalogService catalogService;
    private final StatsService statsService;
    private final AppProperties properties;

    public CartService(StringRedisTemplate redis, MongoTemplate mongoTemplate,
                       CatalogService catalogService, StatsService statsService,
                       AppProperties properties) {
        this.redis = redis;
        this.mongoTemplate = mongoTemplate;
        this.catalogService = catalogService;
        this.statsService = statsService;
        this.properties = properties;
    }

    public CartView addItem(String buyerId, String productId, int quantity) {
        Product product = catalogService.requireActive(productId);
        String key = key(buyerId);
        boolean existed = Boolean.TRUE.equals(redis.hasKey(key));

        Long newQuantity = redis.opsForHash().increment(key, productId, quantity);
        if (newQuantity != null && newQuantity > product.getStock()) {
            redis.opsForHash().put(key, productId, String.valueOf(product.getStock()));
        }
        redis.expire(key, properties.getCartTtl());
        if (!existed) {
            statsService.cartCreated();
        }
        return view(buyerId);
    }

    public CartView setQuantity(String buyerId, String productId, int quantity) {
        Product product = catalogService.requireActive(productId);
        String key = key(buyerId);
        if (quantity <= 0) {
            redis.opsForHash().delete(key, productId);
        } else {
            int capped = Math.min(quantity, Math.max(product.getStock(), 0));
            redis.opsForHash().put(key, productId, String.valueOf(capped));
            redis.expire(key, properties.getCartTtl());
        }
        return view(buyerId);
    }

    public CartView removeItem(String buyerId, String productId) {
        redis.opsForHash().delete(key(buyerId), productId);
        return view(buyerId);
    }

    public void clear(String buyerId) {
        redis.delete(key(buyerId));
    }

    /** Quantites brutes, utilisees par la prise de commande. */
    public Map<String, Integer> quantities(String buyerId) {
        Map<Object, Object> entries = redis.opsForHash().entries(key(buyerId));
        Map<String, Integer> result = new LinkedHashMap<>();
        entries.forEach((field, value) -> {
            try {
                int quantity = Integer.parseInt(String.valueOf(value));
                if (quantity > 0) {
                    result.put(String.valueOf(field), quantity);
                }
            } catch (NumberFormatException ignored) {
                // Valeur corrompue : ignoree, elle sera nettoyee au prochain passage.
            }
        });
        return result;
    }

    public CartView view(String buyerId) {
        String key = key(buyerId);
        Map<Object, Object> entries = redis.opsForHash().entries(key);
        if (entries.isEmpty()) {
            return CartView.empty(buyerId);
        }

        List<String> productIds = entries.keySet().stream().map(String::valueOf).toList();
        List<Product> products = mongoTemplate.find(
                Query.query(Criteria.where("_id").in(productIds)), Product.class);
        Map<String, Product> byId = new LinkedHashMap<>();
        products.forEach(product -> byId.put(product.getId(), product));

        List<CartLine> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        int itemCount = 0;

        for (String productId : productIds) {
            Product product = byId.get(productId);
            if (product == null || !product.isActive()) {
                redis.opsForHash().delete(key, productId);
                continue;
            }
            int quantity;
            try {
                quantity = Integer.parseInt(String.valueOf(entries.get(productId)));
            } catch (NumberFormatException e) {
                continue;
            }
            if (quantity <= 0) {
                continue;
            }
            BigDecimal unitPrice = product.getPrice();
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
            String photo = product.getPhotos().isEmpty() ? null : product.getPhotos().get(0);
            lines.add(new CartLine(product.getId(), product.getName(), product.getCategory(),
                    product.getUnit(), product.getPackaging(), photo, product.getProducerId(),
                    product.getProducerName(), product.getRegion(), unitPrice, quantity,
                    product.getStock(), lineTotal));
            subtotal = subtotal.add(lineTotal);
            itemCount += quantity;
        }

        Long ttl = redis.getExpire(key, TimeUnit.SECONDS);
        return new CartView(buyerId, lines, subtotal, itemCount, ttl == null ? -1 : ttl);
    }

    private String key(String buyerId) {
        return CART_PREFIX + buyerId;
    }
}
