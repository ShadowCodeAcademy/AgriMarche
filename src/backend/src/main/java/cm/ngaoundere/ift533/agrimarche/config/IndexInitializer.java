package cm.ngaoundere.ift533.agrimarche.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.data.mongodb.core.index.TextIndexDefinition;
import org.springframework.stereotype.Component;


/**
 * Cree les index necessaires au catalogue et aux requetes metier (E8).
 * Les mesures avant/apres index sont produites par {@code /api/lab/bench}.
 */
@Component
@Order(1)
public class IndexInitializer implements ApplicationRunner {

    public static final String TEXT_INDEX_NAME = "product_text";

    private static final Logger log = LoggerFactory.getLogger(IndexInitializer.class);

    private final MongoTemplate mongoTemplate;

    public IndexInitializer(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            createIndexes();
        } catch (RuntimeException e) {
            log.warn("Creation des index impossible (base indisponible ?) : {}", e.getMessage());
        }
    }

    public void createIndexes() {
        IndexOperations products = mongoTemplate.indexOps("products");
        TextIndexDefinition text = TextIndexDefinition.builder()
                .named(TEXT_INDEX_NAME)
                .onField("name", 3.0f)
                .onField("description", 1.5f)
                .onField("variety")
                .onField("category")
                .withDefaultLanguage("french")
                .build();
        products.ensureIndex(text);
        products.ensureIndex(categoryPriceIndex());
        products.ensureIndex(new Index().on("region", Sort.Direction.ASC)
                .on("category", Sort.Direction.ASC).on("price", Sort.Direction.ASC));
        products.ensureIndex(new Index().on("producerId", Sort.Direction.ASC)
                .on("createdAt", Sort.Direction.DESC));
        products.ensureIndex(stockIndex());
        products.ensureIndex(new Index().on("soldTotal", Sort.Direction.DESC));

        IndexOperations orders = mongoTemplate.indexOps("orders");
        orders.ensureIndex(new Index().on("buyerId", Sort.Direction.ASC).on("createdAt", Sort.Direction.DESC));
        orders.ensureIndex(new Index().on("items.producerId", Sort.Direction.ASC)
                .on("createdAt", Sort.Direction.DESC));
        orders.ensureIndex(new Index().on("createdAt", Sort.Direction.DESC));
        orders.ensureIndex(new Index().on("status", Sort.Direction.ASC));

        IndexOperations reviews = mongoTemplate.indexOps("reviews");
        reviews.ensureIndex(new Index().on("productId", Sort.Direction.ASC)
                .on("createdAt", Sort.Direction.DESC));
        reviews.ensureIndex(new Index().on("productId", Sort.Direction.ASC)
                .on("buyerId", Sort.Direction.ASC).unique());

        mongoTemplate.indexOps("producers").ensureIndex(
                new Index().on("region", Sort.Direction.ASC).on("name", Sort.Direction.ASC));

        log.info("Index MongoDB verifies (produits, commandes, avis, producteurs)");
    }

    private Index stockIndex() {
        return new Index().on("stock", Sort.Direction.ASC);
    }

    private Index categoryPriceIndex() {
        return new Index().on("category", Sort.Direction.ASC).on("price", Sort.Direction.ASC);
    }

    /** Utilise par le banc d'essai (E8) pour mesurer une requete sans index. */
    public void dropStockIndex() {
        dropSilently("stock_1");
    }

    public void ensureStockIndex() {
        mongoTemplate.indexOps("products").ensureIndex(stockIndex());
    }

    public void dropCategoryPriceIndex() {
        dropSilently("category_1_price_1");
    }

    public void ensureCategoryPriceIndex() {
        mongoTemplate.indexOps("products").ensureIndex(categoryPriceIndex());
    }

    private void dropSilently(String indexName) {
        try {
            mongoTemplate.indexOps("products").dropIndex(indexName);
        } catch (RuntimeException ignored) {
            // L'index n'existe pas : la mesure "sans index" reste valide.
        }
    }
}
