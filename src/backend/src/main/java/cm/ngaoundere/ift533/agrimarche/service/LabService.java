package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.config.IndexInitializer;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.BenchReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.ExplainReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.LabReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.OrderRaceReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.PlaceOrderRequest;
import cm.ngaoundere.ift533.agrimarche.web.error.BusinessException;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Filters.gt;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.inc;

/**
 * Laboratoire des exigences E4 (panne / coherence), E5 (mises a jour
 * concurrentes) et E8 (mesures avant / apres index).
 */
@Service
public class LabService {

    private static final String DEMO_PRODUCT_ID = "p-lab-last-bag";
    private static final String DEMO_STOCK_ID = "last-bag";

    private final MongoTemplate mongoTemplate;
    private final OrderService orderService;
    private final CartService cartService;
    private final IndexInitializer indexInitializer;
    private final AppProperties properties;

    public LabService(MongoTemplate mongoTemplate, OrderService orderService, CartService cartService,
                      IndexInitializer indexInitializer, AppProperties properties) {
        this.mongoTemplate = mongoTemplate;
        this.orderService = orderService;
        this.cartService = cartService;
        this.indexInitializer = indexInitializer;
        this.properties = properties;
    }

    /**
     * E5 : deux acheteurs (ou plus) commandent le dernier sac.
     * "naive" lit puis ecrit -> survente ; "safe" utilise une mise a jour
     * conditionnelle atomique -> un seul gagnant.
     */
    public LabReport concurrency(String mode, int buyers) {
        String normalized = "naive".equalsIgnoreCase(mode) ? "naive" : "safe";
        int clients = Math.min(Math.max(buyers, 2), 50);
        MongoCollection<Document> stock = mongoTemplate.getCollection("lab_stock");

        stock.deleteOne(eq("_id", DEMO_STOCK_ID));
        stock.insertOne(new Document("_id", DEMO_STOCK_ID).append("stock", 1).append("sold", 0));

        AtomicInteger success = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(clients);
        AtomicReference<String> error = new AtomicReference<>();
        long startedAt = System.nanoTime();

        ExecutorService pool = Executors.newFixedThreadPool(clients);
        for (int i = 0; i < clients; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    if ("naive".equals(normalized)) {
                        Document current = stock.find(eq("_id", DEMO_STOCK_ID)).first();
                        int stockValue = current == null ? 0 : current.getInteger("stock", 0);
                        Thread.sleep(25);
                        if (stockValue > 0) {
                            stock.updateOne(eq("_id", DEMO_STOCK_ID),
                                    combine(new Document("$set", new Document("stock", stockValue - 1)),
                                            inc("sold", 1)));
                            success.incrementAndGet();
                        } else {
                            failures.incrementAndGet();
                        }
                    } else {
                        Document updated = stock.findOneAndUpdate(
                                and(eq("_id", DEMO_STOCK_ID), gt("stock", 0)),
                                combine(inc("stock", -1), inc("sold", 1)),
                                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
                        if (updated != null) {
                            success.incrementAndGet();
                        } else {
                            failures.incrementAndGet();
                        }
                    }
                } catch (Exception e) {
                    error.compareAndSet(null, e.getMessage());
                    failures.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        try {
            done.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        pool.shutdownNow();
        long durationMs = (System.nanoTime() - startedAt) / 1_000_000;

        Document result = stock.find(eq("_id", DEMO_STOCK_ID)).first();
        int remaining = result == null ? 0 : result.getInteger("stock", 0);
        int sold = result == null ? 0 : result.getInteger("sold", 0);
        boolean oversold = sold > 1;

        String explanation = "naive".equals(normalized)
                ? "Lecture puis ecriture non atomique : " + sold
                + " ventes pour 1 sac disponible. La survente est invisible pour chaque client pris isolement."
                : "Mise a jour conditionnelle {stock: {$gt: 0}} + $inc : " + success.get()
                + " commande acceptee, les autres recoivent un conflit 409 (stock epuise).";
        if (error.get() != null) {
            explanation += " Erreur observee : " + error.get();
        }

        return new LabReport(normalized, clients, 1, success.get(), failures.get(),
                remaining, sold, oversold, durationMs, explanation);
    }

    /**
     * Variante "bout en bout" : de vrais paniers Redis et de vraies commandes
     * MongoDB (transaction) sur un produit a stock unique.
     */
    public OrderRaceReport orderRace(int buyers) {
        int clients = Math.min(Math.max(buyers, 2), 20);
        Product product = ensureDemoProduct();

        List<String> buyerIds = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            String buyerId = "lab-buyer-" + (System.currentTimeMillis() % 100000) + "-" + i;
            buyerIds.add(buyerId);
            cartService.clear(buyerId);
            cartService.addItem(buyerId, product.getId(), 1);
        }

        AtomicInteger confirmed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<String> orderIds = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(clients);
        long startedAt = System.nanoTime();

        ExecutorService pool = Executors.newFixedThreadPool(clients);
        for (String buyerId : buyerIds) {
            pool.submit(() -> {
                try {
                    start.await();
                    var order = orderService.placeOrder(buyerId,
                            new PlaceOrderRequest("Laboratoire " + buyerId, "Ngaoundere",
                                    "699000000", "MTN-MOMO"));
                    confirmed.incrementAndGet();
                    orderIds.add(order.getId());
                } catch (BusinessException e) {
                    rejected.incrementAndGet();
                } catch (Exception e) {
                    rejected.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        try {
            done.await(45, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        pool.shutdownNow();
        long durationMs = (System.nanoTime() - startedAt) / 1_000_000;

        Product after = mongoTemplate.findById(product.getId(), Product.class);
        int remaining = after == null ? 0 : after.getStock();
        String conclusion = confirmed.get() == 1
                ? "Un seul acheteur obtient le dernier sac : la transaction MongoDB et la mise a jour "
                + "conditionnelle empechent la survente."
                : "SURVENTE : " + confirmed.get() + " commandes confirmees pour 1 sac.";

        return new OrderRaceReport(product.getId(), clients, 1, confirmed.get(), rejected.get(),
                remaining, durationMs, List.copyOf(orderIds), conclusion);
    }

    private Product ensureDemoProduct() {
        Product existing = mongoTemplate.findById(DEMO_PRODUCT_ID, Product.class);
        Product product = existing == null ? new Product() : existing;
        product.setId(DEMO_PRODUCT_ID);
        product.setProducerId("prod-demo");
        product.setProducerName("Producteur de demonstration");
        product.setRegion("Adamaoua");
        product.setCity("Ngaoundere");
        product.setName("Dernier sac d'igname (laboratoire)");
        product.setCategory("igname");
        product.setVariety("Igname blanche");
        product.setUnit("sac 50 kg");
        product.setPackaging("sac de 50 kg");
        product.setDescription("Produit technique utilise par les experiences de concurrence (E5).");
        product.setPrice(new BigDecimal("12000"));
        product.setStock(1);
        product.setActive(true);
        product.setCreatedAt(existing == null ? Instant.now() : existing.getCreatedAt());
        product.setUpdatedAt(Instant.now());
        return mongoTemplate.save(product);
    }

    /** E8 : mesure la meme requete avant et apres creation de l'index. */
    public BenchReport bench(String target) {
        String normalized = "category".equalsIgnoreCase(target) ? "category" : "stock";
        ExplainReport without;
        ExplainReport with;

        if ("category".equals(normalized)) {
            Document filter = new Document("category", "igname");
            Document sort = new Document("price", 1);
            indexInitializer.dropCategoryPriceIndex();
            without = explain("Q1 sans index (category + tri prix)", filter, sort);
            indexInitializer.ensureCategoryPriceIndex();
            with = explain("Q1 avec index category_1_price_1", filter, sort);
        } else {
            Document filter = new Document("stock", new Document("$lt", properties.getLowStockThreshold()));
            Document sort = new Document("stock", 1);
            indexInitializer.dropStockIndex();
            without = explain("Q5 sans index (stock)", filter, sort);
            indexInitializer.ensureStockIndex();
            with = explain("Q5 avec index stock_1", filter, sort);
        }

        double docsRatio = with.documentsExamined() == 0 ? 1.0
                : Math.round(without.documentsExamined() * 100.0 / with.documentsExamined()) / 100.0;
        double timeRatio = (with.executionTimeMs() <= 0 || without.executionTimeMs() <= 0) ? 1.0
                : Math.round(without.executionTimeMs() * 100.0 / with.executionTimeMs()) / 100.0;

        String timeText = (with.executionTimeMs() <= 0 || without.executionTimeMs() <= 0)
                ? "temps trop court pour etre significatif (< 1 ms, relancer sur le volume complet)"
                : "temps x" + timeRatio;
        String conclusion = "Index " + (with.indexUsed() == null ? "absent" : with.indexUsed())
                + " : documents examines x" + docsRatio + ", " + timeText + ".";

        return new BenchReport(normalized, without, with, docsRatio, timeRatio, conclusion);
    }

    private ExplainReport explain(String label, Document filter, Document sort) {
        Document command = new Document("explain", new Document("find", "products")
                .append("filter", filter)
                .append("sort", sort)
                .append("limit", 50))
                .append("verbosity", "executionStats");
        Document result = mongoTemplate.getDb().runCommand(command);
        Document stats = result.get("executionStats", Document.class);
        if (stats == null) {
            return new ExplainReport(label, 0, 0, 0, 0, "INCONNU", null);
        }
        Document stages = stats.get("executionStages", Document.class);
        long docs = toLong(stats.get("totalDocsExamined"));
        long keys = toLong(stats.get("totalKeysExamined"));
        long returned = toLong(stats.get("nReturned"));
        double millis = toLong(stats.get("executionTimeMillis"));
        String stage = stages == null ? "INCONNU" : stages.getString("stage");
        String index = stages == null ? null : findIndexName(stages);
        return new ExplainReport(label, docs, keys, returned, millis, stage, index);
    }

    private String findIndexName(Document stage) {
        if (stage.containsKey("indexName")) {
            return stage.getString("indexName");
        }
        for (String key : stage.keySet()) {
            Object value = stage.get(key);
            if (value instanceof Document child) {
                String found = findIndexName(child);
                if (found != null) {
                    return found;
                }
            } else if (value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Document child) {
                        String found = findIndexName(child);
                        if (found != null) {
                            return found;
                        }
                    }
                }
            }
        }
        return null;
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    /** Utilise par le script de panne pour ecrire directement avec un writeConcern donne. */
    public void resetDemoStock() {
        MongoCollection<Document> stock = mongoTemplate.getCollection("lab_stock");
        stock.deleteOne(eq("_id", DEMO_STOCK_ID));
        stock.insertOne(new Document("_id", DEMO_STOCK_ID).append("stock", 1).append("sold", 0));
    }

    public BenchReport benchOrFail(String target) {
        if (!"stock".equalsIgnoreCase(target) && !"category".equalsIgnoreCase(target)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "CIBLE_INCONNUE",
                    "Cible attendue : stock ou category");
        }
        return bench(target);
    }
}
