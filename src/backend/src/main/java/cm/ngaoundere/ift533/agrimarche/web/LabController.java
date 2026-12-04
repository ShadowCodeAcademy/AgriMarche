package cm.ngaoundere.ift533.agrimarche.web;

import cm.ngaoundere.ift533.agrimarche.config.IndexInitializer;
import cm.ngaoundere.ift533.agrimarche.service.LabService;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.BenchReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.LabReport;
import cm.ngaoundere.ift533.agrimarche.web.dto.LabDtos.OrderRaceReport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/lab")
public class LabController {

    private final LabService labService;
    private final IndexInitializer indexInitializer;

    public LabController(LabService labService, IndexInitializer indexInitializer) {
        this.labService = labService;
        this.indexInitializer = indexInitializer;
    }

    /** E5 : survente avec lecture puis ecriture, puis correction atomique. */
    @PostMapping("/concurrency")
    public LabReport concurrency(@RequestParam(defaultValue = "safe") String mode,
                                 @RequestParam(defaultValue = "20") int buyers) {
        return labService.concurrency(mode, buyers);
    }

    /** E5 bout en bout : vrais paniers Redis + vraies commandes transactionnelles. */
    @PostMapping("/orders")
    public OrderRaceReport orders(@RequestParam(defaultValue = "10") int buyers) {
        return labService.orderRace(buyers);
    }

    /** E8 : mesure avant / apres index sur la meme requete. */
    @GetMapping("/bench")
    public BenchReport bench(@RequestParam(defaultValue = "stock") String target) {
        return labService.benchOrFail(target);
    }

    @PostMapping("/indexes/recreate")
    public Map<String, Object> recreateIndexes() {
        indexInitializer.createIndexes();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("message", "Index recrees (catalogue, commandes, avis, producteurs)");
        return body;
    }

    @PostMapping("/stock/reset")
    public Map<String, Object> resetStock() {
        labService.resetDemoStock();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "ok");
        body.put("message", "Stock du laboratoire remis a 1");
        return body;
    }
}
