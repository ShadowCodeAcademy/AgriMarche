package cm.ngaoundere.ift533.agrimarche.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** Origines autorisees par CORS (front-end React). */
    private List<String> corsOrigins = new ArrayList<>(List.of("http://localhost:5173"));

    /** Utilise une transaction MongoDB multi-documents pour passer commande. */
    private boolean transactionsEnabled = true;

    /** Duree de vie du panier Redis (F3 : 30 minutes d'inactivite). */
    private Duration cartTtl = Duration.ofMinutes(30);

    /** TTL du cache "prix du jour" (F5). */
    private Duration dailyPriceTtl = Duration.ofHours(2);

    /** Seuil de stock faible (Q5). */
    private int lowStockThreshold = 15;

    private final Seed seed = new Seed();

    public List<String> getCorsOrigins() {
        return corsOrigins;
    }

    public void setCorsOrigins(List<String> corsOrigins) {
        this.corsOrigins = corsOrigins;
    }

    public boolean isTransactionsEnabled() {
        return transactionsEnabled;
    }

    public void setTransactionsEnabled(boolean transactionsEnabled) {
        this.transactionsEnabled = transactionsEnabled;
    }

    public Duration getCartTtl() {
        return cartTtl;
    }

    public void setCartTtl(Duration cartTtl) {
        this.cartTtl = cartTtl;
    }

    public Duration getDailyPriceTtl() {
        return dailyPriceTtl;
    }

    public void setDailyPriceTtl(Duration dailyPriceTtl) {
        this.dailyPriceTtl = dailyPriceTtl;
    }

    public int getLowStockThreshold() {
        return lowStockThreshold;
    }

    public void setLowStockThreshold(int lowStockThreshold) {
        this.lowStockThreshold = lowStockThreshold;
    }

    public Seed getSeed() {
        return seed;
    }

    public static class Seed {
        private boolean enabled = false;
        private long randomSeed = 42L;
        private int producers = 2000;
        private int products = 10000;
        private int orders = 200000;
        private int reviews = 30000;
        private int buyers = 5000;
        private boolean exitAfter = false;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getRandomSeed() {
            return randomSeed;
        }

        public void setRandomSeed(long randomSeed) {
            this.randomSeed = randomSeed;
        }

        public int getProducers() {
            return producers;
        }

        public void setProducers(int producers) {
            this.producers = producers;
        }

        public int getProducts() {
            return products;
        }

        public void setProducts(int products) {
            this.products = products;
        }

        public int getOrders() {
            return orders;
        }

        public void setOrders(int orders) {
            this.orders = orders;
        }

        public int getReviews() {
            return reviews;
        }

        public void setReviews(int reviews) {
            this.reviews = reviews;
        }

        public int getBuyers() {
            return buyers;
        }

        public void setBuyers(int buyers) {
            this.buyers = buyers;
        }

        public boolean isExitAfter() {
            return exitAfter;
        }

        public void setExitAfter(boolean exitAfter) {
            this.exitAfter = exitAfter;
        }
    }
}
