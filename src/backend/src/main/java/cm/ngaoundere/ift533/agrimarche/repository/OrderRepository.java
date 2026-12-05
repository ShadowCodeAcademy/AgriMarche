package cm.ngaoundere.ift533.agrimarche.repository;

import cm.ngaoundere.ift533.agrimarche.domain.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface OrderRepository extends MongoRepository<Order, String> {

    Page<Order> findByBuyerIdOrderByCreatedAtDesc(String buyerId, Pageable pageable);

    long countByBuyerId(String buyerId);

    boolean existsByBuyerIdAndItemsProductId(String buyerId, String productId);
}
