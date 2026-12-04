package cm.ngaoundere.ift533.agrimarche.web.dto;

import java.math.BigDecimal;
import java.util.List;

/** DTO du laboratoire (E4, E5, E8). */
public final class LabDtos {

    private LabDtos() {
    }

    /**
     * Resultat d'une experience de concurrence : survente avec lecture puis
     * ecriture ("naive") ou correction atomique ("safe").
     */
    public record LabReport(
            String mode,
            int buyers,
            int initialStock,
            int successfulOrders,
            int failedOrders,
            int remainingStock,
            int soldQuantity,
            boolean oversold,
            long durationMs,
            String explanation) {
    }

    /** Mesure d'une requete via explain("executionStats"). */
    public record ExplainReport(
            String label,
            long documentsExamined,
            long keysExamined,
            long returned,
            double executionTimeMs,
            String winningStage,
            String indexUsed) {
    }

    /** Comparaison avant / apres creation d'index (E8). */
    public record BenchReport(
            String target,
            ExplainReport withoutIndex,
            ExplainReport withIndex,
            double docsRatio,
            double timeRatio,
            String conclusion) {
    }

    /** Concurrence sur de vraies commandes (panier Redis + transaction Mongo). */
    public record OrderRaceReport(
            String productId,
            int buyers,
            int initialStock,
            int confirmedOrders,
            int rejectedOrders,
            int remainingStock,
            long durationMs,
            List<String> orderIds,
            String conclusion) {
    }

    public record ConversionReport(
            long cartsCreated,
            long orders,
            double conversionRate,
            List<java.util.Map<String, Object>> daily) {
    }

    public record NeverSoldReport(long count, List<java.util.Map<String, Object>> sample) {
    }

    public record OverviewReport(
            long producers,
            long products,
            long orders,
            BigDecimal revenue30d,
            long orders30d,
            double averageBasket30d,
            double weeklyGrowth) {
    }
}
