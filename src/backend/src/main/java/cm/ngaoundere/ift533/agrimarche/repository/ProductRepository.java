package cm.ngaoundere.ift533.agrimarche.repository;

import cm.ngaoundere.ift533.agrimarche.domain.Product;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ProductRepository extends MongoRepository<Product, String> {

    List<Product> findByProducerId(String producerId);

    List<Product> findTop20ByStockLessThanAndActiveTrueOrderByStockAsc(int threshold);
}
