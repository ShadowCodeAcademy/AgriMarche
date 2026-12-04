package cm.ngaoundere.ift533.agrimarche.seed;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.config.IndexInitializer;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.UpdateOneModel;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Generateur de donnees reproductible (E7).
 *
 * <p>Volume par defaut : 2 000 producteurs, 10 000 produits, 200 000 commandes,
 * 30 000 avis. La graine est fixe ({@code app.seed.random-seed=42}) : deux
 * executions produisent exactement le meme jeu de donnees.</p>
 *
 * <p>Usage : {@code java -jar agrimarche.jar --app.seed.enabled=true
 * --app.seed.orders=200000 --app.seed.exit-after=true} ou {@code scripts/seed.sh}.</p>
 */
@Component
@ConditionalOnProperty(prefix = "app.seed", name = "enabled", havingValue = "true")
public class DataGenerator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataGenerator.class);

    private static final String[] FIRST_NAMES = {
            "Adamou", "Aissatou", "Bouba", "Djaïli", "Emmanuel", "Fatima", "Garba", "Hawa",
            "Ibrahim", "Jeanne", "Mahamat", "Mariama", "Nadia", "Oumarou", "Pauline", "Ramatou",
            "Sali", "Tchouli", "Yacouba", "Zara", "Aminatou", "Bertrand", "Céline", "Daouda",
            "Estelle", "Falmata", "Gilbert", "Hortense", "Idriss", "Josiane"
    };

    private static final String[] LAST_NAMES = {
            "Abdoulaye", "Bello", "Danpoullo", "Eto'o", "Fotso", "Garga", "Hamadou", "Issa",
            "Japhet", "Kamdem", "Lamine", "Moussa", "Njoya", "Oumarou", "Pondi", "Sali",
            "Tchamba", "Wandji", "Yaya", "Zakari", "Aïssa", "Biya", "Djoumessi", "Essomba"
    };

    private static final String[] COOPERATIVES = {
            "Coopérative des producteurs de l'Adamaoua",
            "GIC Maïs Vert de Meiganga",
            "Union des maraîchers de Tibati",
            "Réseau AgriNord de Garoua",
            "GIE Oignon de Ngaoundéré",
            "Groupement Féminin Vivrier de Banyo"
    };

    private static final List<Region> REGIONS = List.of(
            new Region("Adamaoua", 45, new String[]{"Ngaoundéré", "Meiganga", "Tibati", "Banyo"}),
            new Region("Nord", 25, new String[]{"Garoua", "Guider", "Pitoa"}),
            new Region("Centre", 13, new String[]{"Yaoundé", "Obala", "Mbalmayo"}),
            new Region("Littoral", 9, new String[]{"Douala", "Nkongsamba", "Edéa"}),
            new Region("Ouest", 5, new String[]{"Bafoussam", "Dschang"}),
            new Region("Sud", 3, new String[]{"Ebolowa", "Kribi"}));

    private static final List<Category> CATEGORIES = List.of(
            new Category("igname", new String[]{"Igname blanche", "Igname rouge", "Igname de Ngaoundéré"},
                    "kg", new String[]{"sac 50 kg", "panier 20 kg", "tas"}, 250, 700),
            new Category("mais", new String[]{"Maïs jaune", "Maïs blanc", "Maïs amélioré"},
                    "kg", new String[]{"sac 50 kg", "sac 100 kg"}, 200, 480),
            new Category("oignon", new String[]{"Oignon violet", "Oignon blanc", "Oignon de Galmi"},
                    "kg", new String[]{"filet 25 kg", "sac 50 kg"}, 400, 950),
            new Category("pomme-de-terre", new String[]{"Pomme de terre Spunta", "Pomme de terre Claire"},
                    "kg", new String[]{"sac 50 kg", "filet 10 kg"}, 300, 700),
            new Category("niebe", new String[]{"Niébé blanc", "Niébé rouge"},
                    "kg", new String[]{"sac 50 kg"}, 500, 1100),
            new Category("arachide", new String[]{"Arachide décortiquée", "Arachide en coque"},
                    "kg", new String[]{"sac 25 kg", "sac 50 kg"}, 600, 1400));

    private static final String[] BUYER_CITIES = {"Yaoundé", "Douala", "Ngaoundéré", "Garoua", "Bamenda"};
    private static final String[] PAYMENT_PROVIDERS = {"MTN-MOMO", "ORANGE-MONEY"};
    private static final String[] COMMENTS = {
            "Produit frais et bien conditionné, livraison rapide.",
            "Bonne qualité, je recommande ce producteur.",
            "Le sac correspond à la description, très bon rapport qualité-prix.",
            "Un peu de perte au transport mais le goût est là.",
            "Commande reçue à Yaoundé en deux jours, satisfait.",
            "Marché sérieux, prix honnête pour la région.",
            "Qualité irrégulière cette fois-ci.",
            "Excellent igname, la famille a apprécié.",
            "Conditionnement solide, aucune perte.",
            "Je commanderai de nouveau la semaine prochaine."
    };

    private final MongoTemplate mongoTemplate;
    private final StringRedisTemplate redis;
    private final AppProperties properties;
    private final IndexInitializer indexInitializer;
    private final ApplicationContext applicationContext;

    public DataGenerator(MongoTemplate mongoTemplate, StringRedisTemplate redis, AppProperties properties,
                         IndexInitializer indexInitializer, ApplicationContext applicationContext) {
        this.mongoTemplate = mongoTemplate;
        this.redis = redis;
        this.properties = properties;
        this.indexInitializer = indexInitializer;
        this.applicationContext = applicationContext;
    }

    @Override
    public void run(ApplicationArguments args) {
        AppProperties.Seed seed = properties.getSeed();
        log.info("=== Generation des donnees (graine={}) : {} producteurs, {} produits, {} commandes, {} avis ===",
                seed.getRandomSeed(), seed.getProducers(), seed.getProducts(), seed.getOrders(), seed.getReviews());
        long start = System.currentTimeMillis();
        Random random = new Random(seed.getRandomSeed());

        resetCollections();

        List<Document> producers = generateProducers(random, seed.getProducers());
        List<SeedProduct> products = generateProducts(random, seed.getProducts(), producers);
        Map<String, Long> soldTotals = generateOrders(random, seed.getOrders(), seed.getBuyers(), products);
        Map<String, long[]> ratings = generateReviews(random, seed.getReviews(), seed.getBuyers(), products);
        updateAggregates(products, soldTotals, ratings);
        refreshRedis();

        indexInitializer.createIndexes();

        long elapsed = System.currentTimeMillis() - start;
        log.info("=== Donnees generees en {} s : {} producteurs, {} produits, {} commandes, {} avis ===",
                elapsed / 1000, producers.size(), products.size(), seed.getOrders(), seed.getReviews());

        if (seed.isExitAfter()) {
            log.info("Arret apres generation (app.seed.exit-after=true)");
            SpringApplication.exit(applicationContext, () -> 0);
        }
    }

    private void resetCollections() {
        for (String collection : List.of("producers", "products", "orders", "reviews", "lab_stock")) {
            mongoTemplate.getCollection(collection).drop();
        }
        for (String pattern : List.of("cache:daily-price:*", "bestsellers:week:*", "stats:carts:*")) {
            ScanOptions options = ScanOptions.scanOptions().match(pattern).count(500).build();
            List<String> keys = new ArrayList<>();
            try (Cursor<String> cursor = redis.scan(options)) {
                cursor.forEachRemaining(keys::add);
            }
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        }
        log.info("Collections et caches vides");
    }

    private List<Document> generateProducers(Random random, int count) {
        MongoCollection<Document> collection = mongoTemplate.getCollection("producers");
        List<Document> buffer = new ArrayList<>(1000);
        List<Document> all = new ArrayList<>(count);
        Instant now = Instant.now();

        for (int i = 1; i <= count; i++) {
            Region region = weightedRegion(random);
            String city = region.cities()[random.nextInt(region.cities().length)];
            Document producer = new Document("_id", String.format("prod-%05d", i))
                    .append("name", FIRST_NAMES[random.nextInt(FIRST_NAMES.length)] + " "
                            + LAST_NAMES[random.nextInt(LAST_NAMES.length)])
                    .append("region", region.name())
                    .append("city", city)
                    .append("phone", phone(random))
                    .append("cooperative", COOPERATIVES[random.nextInt(COOPERATIVES.length)])
                    .append("rating", round(3.2 + random.nextDouble() * 1.8, 2))
                    .append("productsCount", 0)
                    .append("createdAt", Date.from(now.minus(Duration.ofDays(30 + random.nextInt(700)))));
            buffer.add(producer);
            all.add(producer);
            if (buffer.size() == 1000) {
                collection.insertMany(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            collection.insertMany(buffer);
        }
        log.info("{} producteurs inseres", count);
        return all;
    }

    private List<SeedProduct> generateProducts(Random random, int count, List<Document> producers) {
        MongoCollection<Document> collection = mongoTemplate.getCollection("products");
        List<Document> buffer = new ArrayList<>(1000);
        List<SeedProduct> products = new ArrayList<>(count);
        Instant now = Instant.now();
        Map<String, Integer> perProducer = new HashMap<>();

        for (int i = 1; i <= count; i++) {
            Document producer = producers.get(random.nextInt(producers.size()));
            String producerId = producer.getString("_id");
            String producerName = producer.getString("name");
            Category category = CATEGORIES.get(random.nextInt(CATEGORIES.size()));
            String variety = category.varieties()[random.nextInt(category.varieties().length)];
            String id = String.format("p-%06d", i);
            int price = category.minPrice() + random.nextInt(category.maxPrice() - category.minPrice());
            int stock = switch (random.nextInt(100)) {
                case 0, 1, 2, 3 -> 0;
                case 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17 -> 1 + random.nextInt(18);
                default -> 20 + random.nextInt(300);
            };

            Document product = new Document("_id", id)
                    .append("producerId", producerId)
                    .append("producerName", producerName)
                    .append("region", producer.getString("region"))
                    .append("city", producer.getString("city"))
                    .append("name", variety)
                    .append("category", category.key())
                    .append("variety", variety)
                    .append("unit", category.unit())
                    .append("packaging", category.packagings()[random.nextInt(category.packagings().length)])
                    .append("photos", List.of())
                    .append("price", new Decimal128(BigDecimal.valueOf(price)))
                    .append("stock", stock)
                    .append("description", " " + variety + " récolté dans l'Adamaoua, trié et conditionné "
                            + "pour le transport vers Yaoundé et Douala.")
                    .append("attributes", attributesFor(category.key(), random))
                    .append("ratingAvg", 0.0)
                    .append("ratingCount", 0)
                    .append("ratingSum", 0L)
                    .append("soldTotal", 0L)
                    .append("active", true)
                    .append("createdAt", Date.from(now.minus(Duration.ofDays(random.nextInt(400)))))
                    .append("updatedAt", Date.from(now));

            buffer.add(product);
            products.add(new SeedProduct(id, variety, category.key(), category.unit(),
                    producerId, producerName, BigDecimal.valueOf(price)));
            perProducer.merge(producerId, 1, Integer::sum);
            if (buffer.size() == 1000) {
                collection.insertMany(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            collection.insertMany(buffer);
        }

        List<UpdateOneModel<Document>> updates = new ArrayList<>();
        long nowMillis = System.currentTimeMillis();
        perProducer.forEach((producerId, value) -> updates.add(new UpdateOneModel<>(
                new Document("_id", producerId),
                new Document("$set", new Document("productsCount", value)))));
        if (!updates.isEmpty()) {
            mongoTemplate.getCollection("producers").bulkWrite(updates);
        }
        log.info("{} produits inseres ({} producteurs concernes)", count, perProducer.size());
        return products;
    }

    private Map<String, Long> generateOrders(Random random, int count, int buyerCount, List<SeedProduct> products) {
        MongoCollection<Document> collection = mongoTemplate.getCollection("orders");
        List<Document> buffer = new ArrayList<>(1000);
        Map<String, Long> soldTotals = new HashMap<>();
        Map<String, Long> weeklySold = new HashMap<>();
        String[] buyerNames = new String[buyerCount + 1];
        for (int i = 1; i <= buyerCount; i++) {
            buyerNames[i] = FIRST_NAMES[random.nextInt(FIRST_NAMES.length)] + " "
                    + LAST_NAMES[random.nextInt(LAST_NAMES.length)];
        }
        Instant now = Instant.now();
        long weeklyThreshold = now.minus(Duration.ofDays(7)).toEpochMilli();

        for (int i = 1; i <= count; i++) {
            int buyerIndex = 1 + random.nextInt(buyerCount);
            int daysAgo = (int) Math.min(364, Math.floor(365 * Math.pow(random.nextDouble(), 1.7)));
            Instant createdAt = now.minus(Duration.ofDays(daysAgo)).minusSeconds(random.nextInt(86400));

            int lineCount = 1 + random.nextInt(4);
            Set<Integer> picked = new HashSet<>();
            while (picked.size() < lineCount) {
                picked.add(random.nextInt(products.size()));
            }

            List<Document> items = new ArrayList<>();
            BigDecimal subtotal = BigDecimal.ZERO;
            for (int index : picked) {
                SeedProduct product = products.get(index);
                int quantity = 1 + random.nextInt(5);
                BigDecimal lineTotal = product.price().multiply(BigDecimal.valueOf(quantity));
                items.add(new Document("productId", product.id())
                        .append("name", product.name())
                        .append("producerId", product.producerId())
                        .append("producerName", product.producerName())
                        .append("category", product.category())
                        .append("unit", product.unit())
                        .append("quantity", quantity)
                        .append("unitPrice", new Decimal128(product.price()))
                        .append("lineTotal", new Decimal128(lineTotal)));
                subtotal = subtotal.add(lineTotal);
            }
            BigDecimal shipping = subtotal.compareTo(new BigDecimal("25000")) >= 0
                    ? BigDecimal.ZERO : new BigDecimal("1500");
            double draw = random.nextDouble();
            String status = draw < 0.90 ? "PAID" : draw < 0.96 ? "DELIVERED" : "CANCELLED";
            String provider = PAYMENT_PROVIDERS[random.nextInt(PAYMENT_PROVIDERS.length)];

            Document order = new Document("_id", String.format("o-%08d", i))
                    .append("buyerId", String.format("b-%05d", buyerIndex))
                    .append("buyerName", buyerNames[buyerIndex])
                    .append("buyerCity", BUYER_CITIES[random.nextInt(BUYER_CITIES.length)])
                    .append("items", items)
                    .append("total", new Decimal128(subtotal.add(shipping)))
                    .append("shippingFee", new Decimal128(shipping))
                    .append("status", status)
                    .append("payment", new Document("provider", provider)
                            .append("phone", phone(random))
                            .append("status", "CANCELLED".equals(status) ? "REFUNDED" : "SUCCESS")
                            .append("reference", "MM-" + Long.toHexString(random.nextLong()).toUpperCase())
                            .append("amount", new Decimal128(subtotal.add(shipping)))
                            .append("paidAt", Date.from(createdAt)))
                    .append("createdAt", Date.from(createdAt));

            if (!"CANCELLED".equals(status)) {
                for (Document item : items) {
                    String productId = item.getString("productId");
                    long quantity = ((Number) item.get("quantity")).longValue();
                    soldTotals.merge(productId, quantity, Long::sum);
                    if (createdAt.toEpochMilli() >= weeklyThreshold) {
                        weeklySold.merge(productId, quantity, Long::sum);
                    }
                }
            }

            buffer.add(order);
            if (buffer.size() == 1000) {
                collection.insertMany(buffer);
                buffer.clear();
                if (i % 50000 == 0) {
                    log.info("  {} / {} commandes inserees", i, count);
                }
            }
        }
        if (!buffer.isEmpty()) {
            collection.insertMany(buffer);
        }

        if (!weeklySold.isEmpty()) {
            String key = weeklyKey();
            weeklySold.forEach((productId, quantity) ->
                    redis.opsForZSet().incrementScore(key, productId, quantity));
            redis.expire(key, Duration.ofDays(9));
        }
        log.info("{} commandes inserees ({} produits vendus cette semaine)", count, weeklySold.size());
        return soldTotals;
    }

    private Map<String, long[]> generateReviews(Random random, int count, int buyerCount, List<SeedProduct> products) {
        if (count <= 0) {
            return Map.of();
        }
        MongoCollection<Document> collection = mongoTemplate.getCollection("reviews");
        List<Document> buffer = new ArrayList<>(1000);
        Map<String, long[]> ratings = new HashMap<>();
        Set<String> seen = new HashSet<>();
        Instant now = Instant.now();
        int inserted = 0;
        int attempt = 0;

        while (inserted < count && attempt < count * 3) {
            attempt++;
            SeedProduct product = products.get(random.nextInt(products.size()));
            String buyerId = String.format("b-%05d", 1 + random.nextInt(buyerCount));
            if (!seen.add(product.id() + "|" + buyerId)) {
                continue;
            }
            int rating = switch (random.nextInt(100)) {
                case 0, 1, 2, 3 -> 2;
                case 4, 5, 6, 7, 8, 9 -> 3;
                case 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24 -> 4;
                default -> 5;
            };
            buffer.add(new Document("_id", String.format("r-%07d", inserted + 1))
                    .append("productId", product.id())
                    .append("productName", product.name())
                    .append("buyerId", buyerId)
                    .append("buyerName", "Acheteur " + buyerId.substring(2))
                    .append("rating", rating)
                    .append("comment", COMMENTS[random.nextInt(COMMENTS.length)])
                    .append("createdAt", Date.from(now.minus(Duration.ofDays(random.nextInt(180))))));
            long[] aggregate = ratings.computeIfAbsent(product.id(), key -> new long[2]);
            aggregate[0] += rating;
            aggregate[1] += 1;
            inserted++;
            if (buffer.size() == 1000) {
                collection.insertMany(buffer);
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) {
            collection.insertMany(buffer);
        }
        log.info("{} avis inseres", inserted);
        return ratings;
    }

    private void updateAggregates(List<SeedProduct> products, Map<String, Long> soldTotals,
                                  Map<String, long[]> ratings) {
        MongoCollection<Document> collection = mongoTemplate.getCollection("products");
        List<UpdateOneModel<Document>> updates = new ArrayList<>(products.size());
        for (SeedProduct product : products) {
            long sold = soldTotals.getOrDefault(product.id(), 0L);
            long[] rating = ratings.getOrDefault(product.id(), new long[]{0, 0});
            double average = rating[1] == 0 ? 0 : round((double) rating[0] / rating[1], 2);
            updates.add(new UpdateOneModel<>(
                    new Document("_id", product.id()),
                    new Document("$set", new Document("soldTotal", sold)
                            .append("ratingSum", rating[0])
                            .append("ratingCount", (int) rating[1])
                            .append("ratingAvg", average))));
            if (updates.size() == 1000) {
                collection.bulkWrite(updates);
                updates.clear();
            }
        }
        if (!updates.isEmpty()) {
            collection.bulkWrite(updates);
        }
        log.info("Compteurs denormalises mis a jour (soldTotal, ratingAvg)");
    }

    private void refreshRedis() {
        redis.delete(List.of("stats:carts:" + java.time.LocalDate.now(java.time.ZoneOffset.UTC)));
    }

    private String weeklyKey() {
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneOffset.UTC);
        java.time.temporal.WeekFields iso = java.time.temporal.WeekFields.ISO;
        return "bestsellers:week:" + today.get(iso.weekBasedYear()) + "-W"
                + String.format("%02d", today.get(iso.weekOfWeekBasedYear()));
    }

    private Map<String, Object> attributesFor(String category, Random random) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        switch (category) {
            case "igname" -> {
                attributes.put("calibre", pick(random, "gros", "moyen", "petit"));
                attributes.put("dureeConservation", pick(random, "2 semaines", "3 semaines", "1 mois"));
            }
            case "mais" -> {
                attributes.put("tauxHumidite", pick(random, "11%", "12%", "13%"));
                attributes.put("typeGrain", pick(random, "grain long", "grain court"));
            }
            case "oignon" -> {
                attributes.put("calibre", pick(random, "moyen", "gros"));
                attributes.put("sechage", pick(random, "soleil", "abri ventilé"));
            }
            case "pomme-de-terre" -> {
                attributes.put("calibre", pick(random, "40-60 mm", "60-80 mm"));
                attributes.put("stadeMaturite", pick(random, "mature", "semi-mature"));
            }
            case "niebe" -> {
                attributes.put("triage", pick(random, "trié main", "non trié"));
                attributes.put("certification", pick(random, "aucune", "bio"));
            }
            default -> {
                attributes.put("qualite", pick(random, "extra", "standard"));
                attributes.put("triage", pick(random, "trié", "non trié"));
            }
        }
        return attributes;
    }

    private String pick(Random random, String... values) {
        return values[random.nextInt(values.length)];
    }

    private Region weightedRegion(Random random) {
        int draw = random.nextInt(100);
        int cumulative = 0;
        for (Region region : REGIONS) {
            cumulative += region.weight();
            if (draw < cumulative) {
                return region;
            }
        }
        return REGIONS.get(0);
    }

    private String phone(Random random) {
        StringBuilder builder = new StringBuilder("6");
        for (int i = 0; i < 8; i++) {
            builder.append(random.nextInt(10));
        }
        return builder.toString();
    }

    private double round(double value, int decimals) {
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).doubleValue();
    }

    private record Region(String name, int weight, String[] cities) {
    }

    private record Category(String key, String[] varieties, String unit, String[] packagings,
                            int minPrice, int maxPrice) {
    }

    private record SeedProduct(String id, String name, String category, String unit,
                               String producerId, String producerName, BigDecimal price) {
    }
}
