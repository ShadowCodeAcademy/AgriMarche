package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.ConversionReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.NeverSoldReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.OverviewReport;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Traitements analytiques (E6) : pipelines d'agregation MongoDB et compteurs
 * Redis. Les resultats sont utilises par le tableau de bord React.
 */
@Service
public class AnalyticsService {

    private static final List<String> PAID_STATUSES = List.of("PAID", "DELIVERED");

    private final MongoTemplate mongoTemplate;
    private final StatsService statsService;

    public AnalyticsService(MongoTemplate mongoTemplate, StatsService statsService) {
        this.mongoTemplate = mongoTemplate;
        this.statsService = statsService;
    }

    /** Chiffre d'affaires par producteur et par mois. */
    public List<Map<String, Object>> revenueByProducerMonth(int limit) {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("status", new Document("$in", PAID_STATUSES))),
                new Document("$unwind", "$items"),
                new Document("$group", new Document("_id", new Document("producerId", "$items.producerId")
                        .append("producerName", "$items.producerName")
                        .append("month", new Document("$dateToString",
                                new Document("format", "%Y-%m").append("date", "$createdAt"))))
                        .append("revenue", new Document("$sum", "$items.lineTotal"))
                        .append("quantity", new Document("$sum", "$items.quantity"))
                        .append("orders", new Document("$addToSet", "$_id"))),
                new Document("$project", new Document("_id", 0)
                        .append("producerId", "$_id.producerId")
                        .append("producerName", "$_id.producerName")
                        .append("month", "$_id.month")
                        .append("revenue", 1)
                        .append("quantity", 1)
                        .append("orders", new Document("$size", "$orders"))),
                new Document("$sort", new Document("month", 1).append("revenue", -1)),
                new Document("$limit", Math.max(1, limit)));
        return aggregateOrders(pipeline);
    }

    /** Q3 : ventes mensuelles d'un producteur. */
    public List<Map<String, Object>> monthlySalesOfProducer(String producerId) {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("status", new Document("$in", PAID_STATUSES))
                        .append("items.producerId", producerId)),
                new Document("$unwind", "$items"),
                new Document("$match", new Document("items.producerId", producerId)),
                new Document("$group", new Document("_id", new Document("$dateToString",
                        new Document("format", "%Y-%m").append("date", "$createdAt")))
                        .append("revenue", new Document("$sum", "$items.lineTotal"))
                        .append("quantity", new Document("$sum", "$items.quantity"))
                        .append("orders", new Document("$sum", 1))),
                new Document("$project", new Document("_id", 0)
                        .append("month", "$_id")
                        .append("revenue", 1)
                        .append("quantity", 1)
                        .append("orders", 1)),
                new Document("$sort", new Document("month", 1)));
        return aggregateOrders(pipeline);
    }

    /** Panier moyen et nombre moyen de lignes par mois. */
    public List<Map<String, Object>> basketStats(int months) {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("status", new Document("$in", PAID_STATUSES))),
                new Document("$group", new Document("_id", new Document("$dateToString",
                        new Document("format", "%Y-%m").append("date", "$createdAt")))
                        .append("orders", new Document("$sum", 1))
                        .append("revenue", new Document("$sum", "$total"))
                        .append("avgBasket", new Document("$avg", "$total"))
                        .append("avgItems", new Document("$avg", new Document("$size", "$items")))),
                new Document("$sort", new Document("_id", -1)),
                new Document("$limit", Math.max(1, months)),
                new Document("$sort", new Document("_id", 1)),
                new Document("$project", new Document("_id", 0)
                        .append("month", "$_id")
                        .append("orders", 1)
                        .append("revenue", 1)
                        .append("avgBasket", new Document("$round", List.of("$avgBasket", 0)))
                        .append("avgItems", new Document("$round", List.of("$avgItems", 2)))));
        return aggregateOrders(pipeline);
    }

    /**
     * Taux de conversion panier vers commande : uniquement les paniers crees
     * dans l'application et les commandes issues de ces paniers (compteurs
     * Redis journaliers). Les commandes historiques generees par le script de
     * seed ne passent pas par un panier : elles ne faussent donc pas le ratio.
     */
    public ConversionReport conversion(int days) {
        int window = days <= 0 ? 7 : Math.min(days, 90);
        LocalDate today = statsService.today();
        Instant since = Instant.now().minus(Duration.ofDays(window));

        List<Document> pipeline = List.of(
                new Document("$match", new Document("createdAt", new Document("$gte", Date.from(since)))
                        .append("status", new Document("$in", PAID_STATUSES))),
                new Document("$group", new Document("_id", new Document("$dateToString",
                        new Document("format", "%Y-%m-%d").append("date", "$createdAt")))
                        .append("orders", new Document("$sum", 1))
                        .append("revenue", new Document("$sum", "$total"))),
                new Document("$sort", new Document("_id", 1)));
        Map<String, Map<String, Object>> mongoByDay = new LinkedHashMap<>();
        aggregateOrders(pipeline).forEach(row -> mongoByDay.put(String.valueOf(row.get("day")), row));

        long carts = 0;
        long ordersFromCarts = 0;
        List<Map<String, Object>> daily = new ArrayList<>();
        for (int i = window - 1; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            long dayCarts = statsService.cartsOn(day);
            long dayOrders = statsService.ordersOn(day);
            carts += dayCarts;
            ordersFromCarts += dayOrders;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("day", day.toString());
            row.put("carts", dayCarts);
            row.put("ordersFromCarts", dayOrders);
            row.put("conversion", dayCarts == 0 ? 0.0
                    : Math.round(dayOrders * 1000.0 / dayCarts) / 10.0);
            Map<String, Object> mongoRow = mongoByDay.get(day.toString());
            row.put("orders", mongoRow == null ? 0L : toLong(mongoRow.get("orders")));
            row.put("revenue", mongoRow == null ? 0.0 : toDouble(mongoRow.get("revenue")));
            daily.add(row);
        }

        double rate = carts == 0 ? 0 : Math.round(ordersFromCarts * 1000.0 / carts) / 10.0;
        return new ConversionReport(carts, ordersFromCarts, rate, daily);
    }

    /** Produits jamais vendus (compteur denormalise soldTotal). */
    public NeverSoldReport neverSold(int sample) {
        var products = mongoTemplate.getCollection("products");
        long count = products.countDocuments(Filters.and(
                Filters.eq("active", true), Filters.eq("soldTotal", 0L)));
        List<Map<String, Object>> rows = new ArrayList<>();
        products.find(Filters.and(Filters.eq("active", true), Filters.eq("soldTotal", 0L)))
                .sort(new Document("createdAt", -1))
                .limit(Math.max(1, sample))
                .projection(new Document("name", 1).append("category", 1)
                        .append("price", 1).append("stock", 1)
                        .append("producerName", 1).append("region", 1))
                .forEach(doc -> rows.add(clean(doc)));
        return new NeverSoldReport(count, rows);
    }

    /** Indicateurs du tableau de bord. */
    public OverviewReport overview() {
        var orders = mongoTemplate.getCollection("orders");
        long producers = mongoTemplate.getCollection("producers").estimatedDocumentCount();
        long products = mongoTemplate.getCollection("products").countDocuments(Filters.eq("active", true));
        long orderCount = orders.estimatedDocumentCount();

        Instant since30 = Instant.now().minus(Duration.ofDays(30));
        Instant since7 = Instant.now().minus(Duration.ofDays(7));
        Instant since14 = Instant.now().minus(Duration.ofDays(14));

        Document revenue30 = aggregateOne(orders, List.of(
                new Document("$match", new Document("createdAt", new Document("$gte", Date.from(since30)))
                        .append("status", new Document("$in", PAID_STATUSES))),
                new Document("$group", new Document("_id", null)
                        .append("revenue", new Document("$sum", "$total"))
                        .append("orders", new Document("$sum", 1))
                        .append("avgBasket", new Document("$avg", "$total")))));

        Document last7 = aggregateOne(orders, List.of(
                new Document("$match", new Document("createdAt", new Document("$gte", Date.from(since7)))
                        .append("status", new Document("$in", PAID_STATUSES))),
                new Document("$group", new Document("_id", null).append("revenue", new Document("$sum", "$total")))));

        Document previous7 = aggregateOne(orders, List.of(
                new Document("$match", new Document("createdAt", new Document("$gte", Date.from(since14))
                        .append("$lt", Date.from(since7)))
                        .append("status", new Document("$in", PAID_STATUSES))),
                new Document("$group", new Document("_id", null).append("revenue", new Document("$sum", "$total")))));

        double current7 = toDouble(last7.get("revenue"));
        double before7 = toDouble(previous7.get("revenue"));
        double growth = before7 == 0 ? 0 : Math.round((current7 - before7) * 1000.0 / before7) / 10.0;

        return new OverviewReport(producers, products, orderCount,
                BigDecimal.valueOf(toDouble(revenue30.get("revenue"))),
                toLong(revenue30.get("orders")),
                Math.round(toDouble(revenue30.get("avgBasket")) * 100) / 100.0,
                growth);
    }

    /** Repartition par categorie (camembert du tableau de bord). */
    public List<Map<String, Object>> catalogByCategory() {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("active", true)),
                new Document("$group", new Document("_id", "$category")
                        .append("products", new Document("$sum", 1))
                        .append("stock", new Document("$sum", "$stock"))
                        .append("revenue", new Document("$sum", new Document("$multiply",
                                List.of("$price", "$soldTotal"))))),
                new Document("$sort", new Document("revenue", -1)),
                new Document("$project", new Document("_id", 0)
                        .append("category", "$_id").append("products", 1)
                        .append("stock", 1)
                        .append("revenue", new Document("$round", List.of("$revenue", 0)))));
        List<Map<String, Object>> rows = new ArrayList<>();
        mongoTemplate.getCollection("products").aggregate(pipeline)
                .forEach(doc -> rows.add(clean(doc)));
        return rows;
    }

    private Document aggregateOne(com.mongodb.client.MongoCollection<Document> collection,
                                  List<Document> pipeline) {
        Document result = collection.aggregate(pipeline).first();
        return result == null ? new Document() : result;
    }

    private List<Map<String, Object>> aggregateOrders(List<Document> pipeline) {
        List<Map<String, Object>> rows = new ArrayList<>();
        mongoTemplate.getCollection("orders").aggregate(pipeline)
                .forEach(doc -> rows.add(clean(doc)));
        return rows;
    }

    private Map<String, Object> clean(Document document) {
        Map<String, Object> map = new LinkedHashMap<>();
        document.forEach((key, value) -> map.put(key, cleanValue(value)));
        return map;
    }

    private Object cleanValue(Object value) {
        if (value instanceof Decimal128 decimal) {
            return decimal.bigDecimalValue().doubleValue();
        }
        if (value instanceof ObjectId objectId) {
            return objectId.toHexString();
        }
        if (value instanceof Document document) {
            return clean(document);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(this::cleanValue).toList();
        }
        if (value instanceof Date date) {
            return date.toInstant().toString();
        }
        return value;
    }

    private long toLong(Object value) {
        if (value instanceof Decimal128 decimal) {
            return decimal.longValue();
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return 0L;
    }

    private double toDouble(Object value) {
        if (value instanceof Decimal128 decimal) {
            return decimal.bigDecimalValue().doubleValue();
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        return 0;
    }

}
