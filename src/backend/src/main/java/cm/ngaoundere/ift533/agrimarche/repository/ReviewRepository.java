package cm.ngaoundere.ift533.agrimarche.repository;

import cm.ngaoundere.ift533.agrimarche.domain.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ReviewRepository extends MongoRepository<Review, String> {

    Page<Review> findByProductIdOrderByCreatedAtDesc(String productId, Pageable pageable);

    boolean existsByProductIdAndBuyerId(String productId, String buyerId);
}
