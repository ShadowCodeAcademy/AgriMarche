package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.service.CatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final CatalogService catalogService;

    public MetaController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/filters")
    public Map<String, Object> filters() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("categories", catalogService.categories());
        body.put("regions", catalogService.regions());
        body.put("sorts", java.util.List.of("popular", "price_asc", "price_desc", "recent", "rating"));
        return body;
    }
}
