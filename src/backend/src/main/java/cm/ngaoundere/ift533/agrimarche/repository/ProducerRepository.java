package cm.ngaoundere.ift533.agrimarche.repository;

import cm.ngaoundere.ift533.agrimarche.domain.Producer;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ProducerRepository extends MongoRepository<Producer, String> {

    List<Producer> findByRegionIgnoreCase(String region);
}
