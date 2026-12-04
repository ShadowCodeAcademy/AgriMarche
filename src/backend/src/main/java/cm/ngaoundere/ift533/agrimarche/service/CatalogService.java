package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.repository.ProducerRepository;
import cm.ngaoundere.ift533.agrimarche.web.dto.DailyPrice;
import cm.ngaoundere.ift533.agrimarche.web.dto.ProductRequest;
import cm.ngaoundere.ift533.agrimarche.web.dto.SearchResult;
import cm.ngaoundere.ift533.agrimarche.web.error.BusinessException;
import cm.ngaoundere.ift533.agrimarche.web.error.NotFoundException;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.TextCriteria;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Catalogue : recherche plein texte et filtres (F1, F2), Q1, Q5, prix du jour (F5). */
@Service
public class CatalogService {

    private final MongoTemplate mongoTemplate;
    private final ProducerRepository producerRepository;
    private final PriceCacheService priceCache;
    private final AppProperties properties;

    public CatalogService(MongoTemplate mongoTemplate, ProducerRepository producerRepository,
                          PriceCacheService priceCache, AppProperties properties) {
        this.mongoTemplate = mongoTemplate;
        this.producerRepository = producerRepository;
        this.priceCache = priceCache;
        this.properties = properties;
    }

    /**
     * Q1 : produits d'une categorie tries par prix, avec recherche plein texte
     * et filtres region / fourchette de prix (F2).
     */
    public SearchResult<Product> search(String q, String category, String region, BigDecimal minPrice,
                                        BigDecimal maxPrice, String producerId, String sort,
                                        int page, int size) {
        long start = System.currentTimeMillis();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 60);

        Query countQuery = buildSearchQuery(q, category, region, minPrice, maxPrice, producerId);
        long total = mongoTemplate.count(countQuery, Product.class);

        Query query = buildSearchQuery(q, category, region, minPrice, maxPrice, producerId)
                .with(sortOf(sort))
                .skip((long) safePage * safeSize)
                .limit(safeSize);

        List<Product> items = mongoTemplate.find(query, Product.class);
        return SearchResult.of(items, total, safePage, safeSize, System.currentTimeMillis() - start);
    }

    private Query buildSearchQuery(String q, String category, String region, BigDecimal minPrice,
                                   BigDecimal maxPrice, String producerId) {
        List<Criteria> filters = new ArrayList<>();
        filters.add(Criteria.where("active").is(true));
        if (hasText(category)) {
            filters.add(Criteria.where("category").is(category));
        }
        if (hasText(region)) {
            filters.add(Criteria.where("region").is(region));
        }
        if (hasText(producerId)) {
            filters.add(Criteria.where("producerId").is(producerId));
        }
        if (minPrice != null || maxPrice != null) {
            Criteria price = Criteria.where("price");
            if (minPrice != null) {
                price = price.gte(minPrice);
            }
            if (maxPrice != null) {
                price = price.lte(maxPrice);
            }
            filters.add(price);
        }

        Query query = new Query();
        if (hasText(q)) {
            String[] tokens = Arrays.stream(q.trim().split("\\s+"))
                    .filter(token -> token.length() > 1)
                    .limit(8)
                    .toArray(String[]::new);
            if (tokens.length > 0) {
                query.addCriteria(TextCriteria.forDefaultLanguage().matchingAny(tokens));
            }
        }
        if (!filters.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(filters));
        }
        return query;
    }

    private Sort sortOf(String sort) {
        return switch (sort == null ? "" : sort) {
            case "price_asc" -> Sort.by(Sort.Direction.ASC, "price");
            case "price_desc" -> Sort.by(Sort.Direction.DESC, "price");
            case "recent" -> Sort.by(Sort.Direction.DESC, "createdAt");
            case "rating" -> Sort.by(Sort.Direction.DESC, "ratingAvg");
            default -> Sort.by(Sort.Direction.DESC, "soldTotal");
        };
    }

    public Product require(String id) {
        Product product = mongoTemplate.findById(id, Product.class);
        if (product == null) {
            throw new NotFoundException("Produit introuvable : " + id);
        }
        return product;
    }

    public Product requireActive(String id) {
        Product product = require(id);
        if (!product.isActive()) {
            throw new BusinessException(HttpStatus.CONFLICT, "PRODUIT_INACTIF",
                    "Ce produit n'est plus en vente : " + product.getName());
        }
        return product;
    }

    public DailyPrice dailyPrice(String id) {
        return priceCache.dailyPrice(requireActive(id));
    }

    /** Q5 : produits en stock faible. */
    public List<Product> lowStock(Integer threshold) {
        int limitValue = threshold == null ? properties.getLowStockThreshold() : Math.max(0, threshold);
        Query query = Query.query(Criteria.where("stock").lt(limitValue).and("active").is(true))
                .with(Sort.by(Sort.Direction.ASC, "stock"))
                .limit(100);
        return mongoTemplate.find(query, Product.class);
    }

    public List<Product> byProducer(String producerId, int limit) {
        Query query = Query.query(Criteria.where("producerId").is(producerId).and("active").is(true))
                .with(Sort.by(Sort.Direction.DESC, "soldTotal"))
                .limit(Math.min(Math.max(limit, 1), 200));
        return mongoTemplate.find(query, Product.class);
    }

    public List<String> categories() {
        List<String> values = mongoTemplate.findDistinct(new Query(), "category", Product.class, String.class);
        return values.stream().sorted().toList();
    }

    public List<String> regions() {
        List<String> values = mongoTemplate.findDistinct(new Query(), "region", Product.class, String.class);
        return values.stream().sorted().toList();
    }

    public Product create(ProductRequest request) {
        var producer = producerRepository.findById(request.producerId())
                .orElseThrow(() -> new NotFoundException("Producteur introuvable : " + request.producerId()));

        Product product = new Product();
        product.setId("p-" + new ObjectId().toHexString());
        product.setProducerId(producer.getId());
        product.setProducerName(producer.getName());
        product.setRegion(producer.getRegion());
        product.setCity(producer.getCity());
        product.setName(request.name());
        product.setCategory(request.category());
        product.setVariety(request.variety());
        product.setUnit(request.unit() == null ? "kg" : request.unit());
        product.setPackaging(request.packaging());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setStock(request.stock());
        product.setPhotos(request.photos() == null ? List.of() : request.photos());
        product.setAttributes(request.attributes() == null ? new LinkedHashMap<>() : request.attributes());
        product.setRatingAvg(0);
        product.setRatingCount(0);
        product.setSoldTotal(0);
        product.setActive(true);
        product.setCreatedAt(Instant.now());
        product.setUpdatedAt(Instant.now());

        try {
            Product saved = mongoTemplate.insert(product);
            producer.setProductsCount(producer.getProductsCount() + 1);
            producerRepository.save(producer);
            return saved;
        } catch (DuplicateKeyException e) {
            throw new BusinessException(HttpStatus.CONFLICT, "DOUBLON", "Produit deja existant");
        }
    }

    /** F5 : toute modification de prix invalide le cache du prix du jour. */
    public Product updatePrice(String id, BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ONE) < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PRIX_INVALIDE",
                    "Le prix doit etre superieur ou egal a 1 FCFA");
        }
        Product product = require(id);
        if (product.getPrice() != null) {
            product.setOldPrice(product.getPrice());
        }
        product.setPrice(price);
        product.setUpdatedAt(Instant.now());
        Product saved = mongoTemplate.save(product);
        priceCache.invalidate(id);
        return saved;
    }

    public Product updateStock(String id, int stock) {
        if (stock < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "STOCK_INVALIDE", "Le stock ne peut pas etre negatif");
        }
        Product product = require(id);
        product.setStock(stock);
        product.setUpdatedAt(Instant.now());
        return mongoTemplate.save(product);
    }

    public Map<String, Object> statsByCategory() {
        List<Map<String, Object>> rows = new ArrayList<>();
        mongoTemplate.getCollection("products").aggregate(List.of(
                        new org.bson.Document("$match", new org.bson.Document("active", true)),
                        new org.bson.Document("$group", new org.bson.Document("_id", "$category")
                                .append("products", new org.bson.Document("$sum", 1))
                                .append("averagePrice", new org.bson.Document("$avg", "$price"))
                                .append("stock", new org.bson.Document("$sum", "$stock"))),
                        new org.bson.Document("$sort", new org.bson.Document("products", -1))))
                .forEach(doc -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("category", doc.get("_id"));
                    row.put("products", doc.get("products"));
                    row.put("averagePrice", doc.get("averagePrice"));
                    row.put("stock", doc.get("stock"));
                    rows.add(row);
                });
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("categories", rows);
        return result;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    public Pageable pageable(int page, int size) {
        return org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 60));
    }
}
