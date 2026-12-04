package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.domain.OrderItem;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Q4 : les 10 produits les plus vendus de la semaine.
 *
 * <p>Les ventes sont incrementees dans un ensemble trie Redis
 * ({@code bestsellers:week:2026-W49}) au moment de la commande : la lecture du
 * classement est O(log N + 10) et ne touche pas MongoDB. Le repli (cache vide)
 * recalcule le classement par un pipeline d'agregation sur les commandes.</p>
 */
@Service
public class BestsellerService {

    private static final String PREFIX = "bestsellers:week:";

    private final StringRedisTemplate redis;
    private final MongoTemplate mongoTemplate;

    public BestsellerService(StringRedisTemplate redis, MongoTemplate mongoTemplate) {
        this.redis = redis;
        this.mongoTemplate = mongoTemplate;
    }

    public void record(List<OrderItem> items) {
        String key = weekKey();
        for (OrderItem item : items) {
            redis.opsForZSet().incrementScore(key, item.getProductId(), item.getQuantity());
        }
        redis.expire(key, Duration.ofDays(9));
    }

    public List<Map<String, Object>> top(int limit) {
        Set<ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().reverseRangeWithScores(weekKey(), 0, limit - 1L);
        if (tuples == null || tuples.isEmpty()) {
            return fallbackFromMongo(limit);
        }
        List<String> ids = tuples.stream().map(ZSetOperations.TypedTuple::getValue).toList();
        Map<String, Product> byId = new LinkedHashMap<>();
        mongoTemplate.find(Query.query(Criteria.where("_id").in(ids)), Product.class)
                .forEach(p -> byId.put(p.getId(), p));

        List<Map<String, Object>> result = new ArrayList<>();
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            Product product = byId.get(tuple.getValue());
            if (product == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productId", product.getId());
            row.put("name", product.getName());
            row.put("category", product.getCategory());
            row.put("unit", product.getUnit());
            row.put("price", product.getPrice());
            row.put("stock", product.getStock());
            row.put("producerName", product.getProducerName());
            row.put("quantity", tuple.getScore() == null ? 0 : tuple.getScore().longValue());
            result.add(row);
        }
        return result;
    }

    private List<Map<String, Object>> fallbackFromMongo(int limit) {
        Instant since = Instant.now().minus(Duration.ofDays(7));
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("createdAt").gte(since)
                        .and("status").in("PAID", "DELIVERED")),
                Aggregation.unwind("items"),
                Aggregation.group("items.productId")
                        .sum("items.quantity").as("quantity")
                        .last("items.name").as("name")
                        .last("items.unit").as("unit")
                        .last("items.unitPrice").as("price"),
                Aggregation.sort(Sort.Direction.DESC, "quantity"),
                Aggregation.limit(limit),
                Aggregation.project("quantity", "name", "unit", "price").and("_id").as("productId"));
        AggregationResults<Map> results = mongoTemplate.aggregate(aggregation, "orders", Map.class);
        List<Map<String, Object>> rows = new ArrayList<>();
        results.forEach(row -> rows.add(new LinkedHashMap<>((Map<String, Object>) row)));
        return rows;
    }

    public String weekKey() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        WeekFields iso = WeekFields.ISO;
        return PREFIX + today.get(iso.weekBasedYear()) + "-W"
                + String.format("%02d", today.get(iso.weekOfWeekBasedYear()));
    }
}
