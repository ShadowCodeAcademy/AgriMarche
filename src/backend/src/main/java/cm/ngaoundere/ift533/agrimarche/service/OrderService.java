package cm.ngaoundere.ift533.agrimarche.service;

import cm.ngaoundere.ift533.agrimarche.config.AppProperties;
import cm.ngaoundere.ift533.agrimarche.domain.Order;
import cm.ngaoundere.ift533.agrimarche.domain.OrderItem;
import cm.ngaoundere.ift533.agrimarche.domain.Payment;
import cm.ngaoundere.ift533.agrimarche.domain.Product;
import cm.ngaoundere.ift533.agrimarche.repository.OrderRepository;
import cm.ngaoundere.ift533.agrimarche.web.dto.PlaceOrderRequest;
import cm.ngaoundere.ift533.agrimarche.web.error.BusinessException;
import cm.ngaoundere.ift533.agrimarche.web.error.NotFoundException;
import com.mongodb.ClientSessionOptions;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import com.mongodb.client.ClientSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Prise de commande multi-produits (F4) avec decrement atomique des stocks.
 *
 * <p>Le scenario nominal ouvre une transaction MongoDB multi-documents
 * (writeConcern majority) : tous les stocks sont decrementes et la commande est
 * inseree, ou rien du tout. Le test de survente (E5) est expose par
 * {@code /api/lab/concurrency}.</p>
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final BigDecimal FREE_SHIPPING_THRESHOLD = new BigDecimal("25000");
    private static final BigDecimal SHIPPING_FEE = new BigDecimal("1500");

    private final MongoTemplate mongoTemplate;
    private final OrderRepository orderRepository;
    private final CartService cartService;
    private final BestsellerService bestsellerService;
    private final StatsService statsService;
    private final AppProperties properties;

    public OrderService(MongoTemplate mongoTemplate, OrderRepository orderRepository,
                        CartService cartService, BestsellerService bestsellerService,
                        StatsService statsService, AppProperties properties) {
        this.mongoTemplate = mongoTemplate;
        this.orderRepository = orderRepository;
        this.cartService = cartService;
        this.bestsellerService = bestsellerService;
        this.statsService = statsService;
        this.properties = properties;
    }

    public Order placeOrder(String buyerId, PlaceOrderRequest request) {
        Map<String, Integer> quantities = cartService.quantities(buyerId);
        if (quantities.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PANIER_VIDE",
                    "Le panier est vide ou a expire apres 30 minutes d'inactivite");
        }

        List<String> ids = new ArrayList<>(quantities.keySet());
        Map<String, Product> products = new LinkedHashMap<>();
        mongoTemplate.find(Query.query(Criteria.where("_id").in(ids)), Product.class)
                .forEach(product -> products.put(product.getId(), product));

        List<OrderItem> items = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (String productId : ids) {
            Product product = products.get(productId);
            if (product == null || !product.isActive()) {
                throw new BusinessException(HttpStatus.CONFLICT, "PRODUIT_INDISPONIBLE",
                        "Un produit du panier n'est plus disponible : " + productId);
            }
            int quantity = quantities.get(productId);
            items.add(new OrderItem(product.getId(), product.getName(), product.getProducerId(),
                    product.getProducerName(), product.getCategory(), product.getUnit(),
                    quantity, product.getPrice()));
            subtotal = subtotal.add(product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        }

        BigDecimal shipping = subtotal.compareTo(FREE_SHIPPING_THRESHOLD) >= 0
                ? BigDecimal.ZERO : SHIPPING_FEE;
        Order order = buildOrder(buyerId, request, items, subtotal, shipping);

        if (properties.isTransactionsEnabled()) {
            persistInTransaction(order);
        } else {
            persistWithCompensation(order);
        }

        cartService.clear(buyerId);
        bestsellerService.record(order.getItems());
        statsService.orderPlaced();
        log.info("Commande {} : {} lignes, {} FCFA, acheteur {}", order.getId(),
                order.getItems().size(), order.getTotal(), buyerId);
        return order;
    }

    private Order buildOrder(String buyerId, PlaceOrderRequest request, List<OrderItem> items,
                             BigDecimal subtotal, BigDecimal shipping) {
        Order order = new Order();
        order.setBuyerId(buyerId);
        order.setBuyerName(request.buyerName());
        order.setBuyerCity(request.buyerCity() == null ? "Ngaoundere" : request.buyerCity());
        order.setItems(items);
        order.setTotal(subtotal.add(shipping));
        order.setShippingFee(shipping);
        order.setStatus("PAID");
        order.setCreatedAt(Instant.now());

        String provider = request.provider() == null || request.provider().isBlank()
                ? "MTN-MOMO" : request.provider();
        String reference = "MM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        order.setPayment(new Payment(provider, request.phone(), "SUCCESS", reference,
                subtotal.add(shipping), Instant.now()));
        return order;
    }

    /**
     * Chemin nominal : transaction multi-documents. Le primaire peut changer
     * pendant la transaction, MongoDB rejoue alors automatiquement.
     */
    private void persistInTransaction(Order order) {
        MongoDatabaseFactory factory = mongoTemplate.getMongoDatabaseFactory();
        ClientSessionOptions options = ClientSessionOptions.builder().causallyConsistent(true).build();
        try (ClientSession session = factory.getSession(options)) {
            session.startTransaction(TransactionOptions.builder()
                    .writeConcern(WriteConcern.MAJORITY).build());
            MongoOperations tx = mongoTemplate.withSession(session);
            try {
                for (OrderItem item : order.getItems()) {
                    decrementStock(tx, item);
                }
                tx.insert(order);
                session.commitTransaction();
            } catch (RuntimeException e) {
                if (session.hasActiveTransaction()) {
                    session.abortTransaction();
                }
                if (e instanceof BusinessException businessException) {
                    throw businessException;
                }
                if (isTransactionUnsupported(e)) {
                    log.warn("Transactions indisponibles ({}) : repli sur mises a jour conditionnelles + compensation",
                            e.getMessage());
                    persistWithCompensation(order);
                    return;
                }
                throw e;
            }
        }
    }

    /**
     * Repli (instance MongoDB standalone) : chaque stock est decremente par une
     * mise a jour conditionnelle atomique, et les decrements deja faits sont
     * compenses si une ligne echoue.
     */
    private void persistWithCompensation(Order order) {
        List<OrderItem> applied = new ArrayList<>();
        try {
            for (OrderItem item : order.getItems()) {
                decrementStock(mongoTemplate, item);
                applied.add(item);
            }
            mongoTemplate.insert(order);
        } catch (RuntimeException e) {
            for (OrderItem item : applied) {
                mongoTemplate.updateFirst(
                        Query.query(Criteria.where("_id").is(item.getProductId())),
                        new Update().inc("stock", item.getQuantity()).inc("soldTotal", -item.getQuantity()),
                        Product.class);
            }
            throw e;
        }
    }

    private void decrementStock(MongoOperations operations, OrderItem item) {
        Query query = Query.query(Criteria.where("_id").is(item.getProductId())
                .and("stock").gte(item.getQuantity())
                .and("active").is(true));
        Update update = new Update()
                .inc("stock", -item.getQuantity())
                .inc("soldTotal", item.getQuantity())
                .set("updatedAt", Instant.now());
        Product updated = operations.findAndModify(query, update,
                FindAndModifyOptions.options().returnNew(true), Product.class);
        if (updated == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "STOCK_INSUFFISANT",
                    "Stock insuffisant pour " + item.getName() + " (demande : "
                            + item.getQuantity() + ")");
        }
    }

    private boolean isTransactionUnsupported(RuntimeException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return message.contains("transaction numbers are only allowed")
                || message.contains("replica set")
                || message.contains("does not support transactions");
    }

    public Page<Order> ordersOf(String buyerId, Pageable pageable) {
        return orderRepository.findByBuyerIdOrderByCreatedAtDesc(buyerId, pageable);
    }

    public Order require(String orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Commande introuvable : " + orderId));
    }
}
