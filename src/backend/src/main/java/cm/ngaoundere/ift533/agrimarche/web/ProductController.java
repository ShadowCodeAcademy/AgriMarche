package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.domain.Review;
import cm.ngaoundere.ift533.agrimarche.service.BestsellerService;
import cm.ngaoundere.ift533.agrimarche.service.CatalogService;
import cm.ngaoundere.ift533.agrimarche.service.ReviewService;
import cm.ngaoundere.ift533.agrimarche.web.dto.DailyPrice;
import cm.ngaoundere.ift533.agrimarche.web.dto.ProductRequest;
import cm.ngaoundere.ift533.agrimarche.web.dto.ReviewRequest;
import cm.ngaoundere.ift533.agrimarche.web.dto.SearchResult;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final CatalogService catalogService;
    private final ReviewService reviewService;
    private final BestsellerService bestsellerService;

    public ProductController(CatalogService catalogService, ReviewService reviewService,
                             BestsellerService bestsellerService) {
        this.catalogService = catalogService;
        this.reviewService = reviewService;
        this.bestsellerService = bestsellerService;
    }

    /** F2 / Q1 : recherche plein texte + filtres. */
    @GetMapping
    public SearchResult<Product> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @RequestParam(required = false) String producerId,
            @RequestParam(required = false, defaultValue = "popular") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalogService.search(q, category, region, minPrice, maxPrice, producerId, sort, page, size);
    }

    /** Q5 : produits en stock faible. */
    @GetMapping("/low-stock")
    public List<Product> lowStock(@RequestParam(required = false) Integer threshold) {
        return catalogService.lowStock(threshold);
    }

    /** Q4 : top 10 de la semaine (ensemble trie Redis). */
    @GetMapping("/top-week")
    public List<Map<String, Object>> topWeek(@RequestParam(defaultValue = "10") int limit) {
        return bestsellerService.top(Math.min(Math.max(limit, 1), 50));
    }

    @GetMapping("/{id}")
    public Product get(@PathVariable String id) {
        return catalogService.require(id);
    }

    /** F5 : prix du jour servi depuis le cache Redis. */
    @GetMapping("/{id}/daily-price")
    public DailyPrice dailyPrice(@PathVariable String id) {
        return catalogService.dailyPrice(id);
    }

    @GetMapping("/{id}/reviews")
    public SearchResult<Review> reviews(@PathVariable String id,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "10") int size) {
        Page<Review> result = reviewService.reviewsOf(id,
                PageRequest.of(Math.max(0, page), Math.min(Math.max(size, 1), 50)));
        return SearchResult.of(result.getContent(), result.getTotalElements(), page, size, 0);
    }

    @PostMapping("/{id}/reviews")
    public ResponseEntity<Review> review(@PathVariable String id,
                                         @RequestHeader(value = "X-Buyer-Id", defaultValue = "guest") String buyerId,
                                         @Valid @RequestBody ReviewRequest request) {
        Review created = reviewService.add(buyerId, request.buyerName(), id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping
    public ResponseEntity<Product> create(@Valid @RequestBody ProductRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogService.create(request));
    }

    @PatchMapping("/{id}/price")
    public Product updatePrice(@PathVariable String id, @RequestBody Map<String, BigDecimal> body) {
        return catalogService.updatePrice(id, body.get("price"));
    }

    @PatchMapping("/{id}/stock")
    public Product updateStock(@PathVariable String id, @RequestBody Map<String, Integer> body) {
        return catalogService.updateStock(id, body.getOrDefault("stock", 0));
    }
}
