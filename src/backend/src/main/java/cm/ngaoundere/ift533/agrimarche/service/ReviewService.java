package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.domain.Review;
import cm.ngaoundere.ift533.agrimarche.repository.OrderRepository;
import cm.ngaoundere.ift533.agrimarche.repository.ReviewRepository;
import cm.ngaoundere.ift533.agrimarche.web.dto.ReviewRequest;
import cm.ngaoundere.ift533.agrimarche.web.error.BusinessException;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Avis et notes (F6). La moyenne du produit est recalculee par une mise a jour
 * en pipeline (atomique cote serveur), sans lire puis reecrire le document.
 */
@Service
public class ReviewService {

    private final MongoTemplate mongoTemplate;
    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final CatalogService catalogService;

    public ReviewService(MongoTemplate mongoTemplate, ReviewRepository reviewRepository,
                         OrderRepository orderRepository, CatalogService catalogService) {
        this.mongoTemplate = mongoTemplate;
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.catalogService = catalogService;
    }

    public Review add(String buyerId, String buyerName, String productId, ReviewRequest request) {
        Product product = catalogService.requireActive(productId);

        if (reviewRepository.existsByProductIdAndBuyerId(productId, buyerId)) {
            throw new BusinessException(HttpStatus.CONFLICT, "AVIS_EXISTANT",
                    "Vous avez deja note ce produit");
        }
        if (!orderRepository.existsByBuyerIdAndItemsProductId(buyerId, productId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ACHAT_REQUIS",
                    "Seuls les acheteurs ayant commande ce produit peuvent le noter");
        }

        Review review = new Review();
        review.setId("r-" + new ObjectId().toHexString());
        review.setProductId(product.getId());
        review.setProductName(product.getName());
        review.setBuyerId(buyerId);
        review.setBuyerName(buyerName == null || buyerName.isBlank() ? "Acheteur" : buyerName);
        review.setRating(request.rating());
        review.setComment(request.comment());
        review.setCreatedAt(Instant.now());
        Review saved = mongoTemplate.insert(review);

        updateProductRating(product.getId(), request.rating());
        return saved;
    }

    private void updateProductRating(String productId, int rating) {
        List<Document> pipeline = List.of(
                new Document("$set", new Document("ratingSum",
                        new Document("$add", List.of("$ratingSum", rating)))
                        .append("ratingCount", new Document("$add", List.of("$ratingCount", 1)))),
                new Document("$set", new Document("ratingAvg",
                        new Document("$round", List.of(
                                new Document("$divide", List.of("$ratingSum", "$ratingCount")), 2)))));
        mongoTemplate.getCollection("products")
                .updateOne(Filters.eq("_id", productId), pipeline);
    }

    public Page<Review> reviewsOf(String productId, Pageable pageable) {
        return reviewRepository.findByProductIdOrderByCreatedAtDesc(productId, pageable);
    }
}
