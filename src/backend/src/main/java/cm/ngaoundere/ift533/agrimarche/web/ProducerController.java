package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.domain.Producer;
import cm.ngaoundere.ift533.agrimarche.repository.ProducerRepository;
import cm.ngaoundere.ift533.agrimarche.service.AnalyticsService;
import cm.ngaoundere.ift533.agrimarche.service.CatalogService;
import cm.ngaoundere.ift533.agrimarche.web.error.NotFoundException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/producers")
public class ProducerController {

    private final ProducerRepository producerRepository;
    private final CatalogService catalogService;
    private final AnalyticsService analyticsService;

    public ProducerController(ProducerRepository producerRepository, CatalogService catalogService,
                              AnalyticsService analyticsService) {
        this.producerRepository = producerRepository;
        this.catalogService = catalogService;
        this.analyticsService = analyticsService;
    }

    @GetMapping
    public List<Producer> list(@RequestParam(required = false) String region) {
        return region == null || region.isBlank()
                ? producerRepository.findAll()
                : producerRepository.findByRegionIgnoreCase(region);
    }

    @GetMapping("/{id}")
    public Producer get(@PathVariable String id) {
        return producerRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Producteur introuvable : " + id));
    }

    @GetMapping("/{id}/products")
    public List<Product> products(@PathVariable String id,
                                  @RequestParam(defaultValue = "50") int limit) {
        return catalogService.byProducer(id, limit);
    }

    /** Q3 : ventes mensuelles d'un producteur. */
    @GetMapping("/{id}/sales")
    public List<Map<String, Object>> sales(@PathVariable String id) {
        return analyticsService.monthlySalesOfProducer(id);
    }
}
