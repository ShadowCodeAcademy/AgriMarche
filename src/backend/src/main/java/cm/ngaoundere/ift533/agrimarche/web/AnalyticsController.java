package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.service.AnalyticsService;
import cm.ngaoundere.ift533.agrimarche.service.BestsellerService;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.ConversionReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.NeverSoldReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.OverviewReport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;
    private final BestsellerService bestsellerService;

    public AnalyticsController(AnalyticsService analyticsService, BestsellerService bestsellerService) {
        this.analyticsService = analyticsService;
        this.bestsellerService = bestsellerService;
    }

    @GetMapping("/overview")
    public OverviewReport overview() {
        return analyticsService.overview();
    }

    @GetMapping("/revenue")
    public List<Map<String, Object>> revenue(@RequestParam(defaultValue = "150") int limit) {
        return analyticsService.revenueByProducerMonth(limit);
    }

    @GetMapping("/baskets")
    public List<Map<String, Object>> baskets(@RequestParam(defaultValue = "12") int months) {
        return analyticsService.basketStats(months);
    }

    @GetMapping("/conversion")
    public ConversionReport conversion(@RequestParam(defaultValue = "7") int days) {
        return analyticsService.conversion(days);
    }

    @GetMapping("/never-sold")
    public NeverSoldReport neverSold(@RequestParam(defaultValue = "12") int sample) {
        return analyticsService.neverSold(sample);
    }

    @GetMapping("/categories")
    public List<Map<String, Object>> categories() {
        return analyticsService.catalogByCategory();
    }

    @GetMapping("/top-week")
    public List<Map<String, Object>> topWeek(@RequestParam(defaultValue = "10") int limit) {
        return bestsellerService.top(limit);
    }
}
