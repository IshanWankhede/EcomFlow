package com.ecomflow.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.http.HttpTimeoutException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.enums.PaymentStatus;
import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.exceptions.EmptyCartException;
import com.ecomflow.exceptions.InsufficientStockException;
import com.ecomflow.exceptions.InvalidPaymentException;
import com.ecomflow.exceptions.PaymentGatewayException;
import com.ecomflow.exceptions.ProductNotFoundException;
import com.ecomflow.interfaces.Discountable;
import com.ecomflow.interfaces.Payment;
import com.ecomflow.model.Address;
import com.ecomflow.model.Cart;
import com.ecomflow.model.CartItem;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Invoice;
import com.ecomflow.model.Order;
import com.ecomflow.model.OrderItem;
import com.ecomflow.model.PaymentRecord;
import com.ecomflow.payment.CardPayment;
import com.ecomflow.payment.CashOnDelivery;
import com.ecomflow.payment.PendingPayment;
import com.ecomflow.payment.PaymentResult;
import com.ecomflow.payment.RazorpayClient;
import com.ecomflow.payment.RazorpayClient.PaymentLink;
import com.ecomflow.payment.RazorpayPayment;
import com.ecomflow.payment.UPIPayment;
import com.ecomflow.repository.DBConnection;
import com.ecomflow.repository.JdbcPaymentRepository;
import com.ecomflow.repository.OrderRepository;
import com.ecomflow.repository.PaymentRepository;
import com.ecomflow.repository.ProductRepository;
import com.ecomflow.repository.UserRepository;

public class OrderService {
    private static final String NETWORK_TIMEOUT_MESSAGE =
            "Payment status could not be checked due to a network timeout.";

    /*
     * Razorpay checkout reserves stock and records a pending payment atomically, then calls the
     * gateway after releasing the DB connection. Confirmation and cancellation lock the order row
     * so concurrent callbacks cannot confirm twice or restore stock twice.
     */
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CartService cartService;
    private final DiscountService discountService;
    private final PaymentService paymentService;
    private final InventoryService inventoryService;
    private final PaymentRepository paymentRepository;
    private final ConcurrentMap<Integer, Cart> activeRazorpayCarts = new ConcurrentHashMap<>();
    private volatile RazorpayClient razorpayClient;

    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        UserRepository userRepository,
                        CartService cartService,
                        DiscountService discountService,
                        PaymentService paymentService,
                        InventoryService inventoryService) {
        this(orderRepository, productRepository, userRepository, cartService, discountService,
                paymentService, inventoryService, new JdbcPaymentRepository());
    }

    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        UserRepository userRepository,
                        CartService cartService,
                        DiscountService discountService,
                        PaymentService paymentService,
                        InventoryService inventoryService,
                        PaymentRepository paymentRepository) {
        if (orderRepository == null || productRepository == null || userRepository == null || cartService == null ||
            discountService == null || paymentService == null || inventoryService == null || paymentRepository == null) {
            throw new IllegalArgumentException("Dependencies for OrderService cannot be null.");
        }
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.cartService = cartService;
        this.discountService = discountService;
        this.paymentService = paymentService;
        this.inventoryService = inventoryService;
        this.paymentRepository = paymentRepository;
    }

    /**
     * Orchestrates the complete checkout sequence with atomic inventory deduction and immutable snapshots.
     */
    public Invoice placeOrder(Cart cart, String couponCode, String paymentMethod, Address shippingAddress)
            throws EmptyCartException, InsufficientStockException, InvalidPaymentException, ProductNotFoundException {
        return placeOrder(cart, couponCode, paymentMethod, shippingAddress, false);
    }

    public Invoice placeOrder(
            Cart cart,
            String couponCode,
            String paymentMethod,
            Address shippingAddress,
            boolean saveAddressToProfile)
            throws EmptyCartException, InsufficientStockException, InvalidPaymentException, ProductNotFoundException {

        // a. Validate cart isn't empty
        cartService.validateNotEmpty(cart);

        if (shippingAddress == null || !shippingAddress.isComplete()) {
            throw new IllegalArgumentException(
                    "A complete shipping address with a valid pincode is required to place an order.");
        }

        Customer customer = cart.getOwner();

        // e. Pre-validate stock for all items BEFORE deductions (atomic check)
        for (CartItem item : cart.getItems()) {
            int productId = item.getProduct().getProductId();
            int requestedQty = item.getQuantity();
            if (!inventoryService.hasSufficientStock(productId, requestedQty)) {
                int available = inventoryService.getStockLevel(productId);
                throw new InsufficientStockException(String.format(
                        "Cannot place order: Insufficient stock for '%s' (ID #%d). Requested: %d, Available: %d",
                        item.getProduct().getName(), productId, requestedQty, available));
            }
        }

        // b. Resolve and apply discount
        double subtotal = cartService.getTotal(cart);
        Discountable discountStrategy = discountService.resolveDiscount(couponCode);
        double discountAmount = discountStrategy.calculateDiscount(subtotal);
        double finalPayableTotal = Math.max(0.0, subtotal - discountAmount);

        // Resolve payment before writing, but report it successful only after the database commits.
        Payment payment = paymentService.resolvePayment(paymentMethod);
        if (payment instanceof RazorpayPayment) {
            throw new InvalidPaymentException(
                    "Razorpay checkout must use startRazorpayCheckout so payment is verified before order placement.");
        }
        PaymentRecord.Method persistedMethod = methodFor(payment);
        PaymentStatus persistedPaymentStatus = payment instanceof CashOnDelivery
                ? PaymentStatus.PENDING
                : PaymentStatus.SUCCESS;
        String persistedReferenceId = "ecf-" + UUID.randomUUID();

        // Snapshot effective prices so subtype discounts are frozen into the order.
        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItem item : cart.getItems()) {
            orderItems.add(new OrderItem(item.getProduct(), item.getQuantity()));
        }

        // Create Order and freeze final payable total
        Order order = new Order(customer, orderItems);
        order.setTotal(finalPayableTotal);
        order.setShippingAddress(shippingAddress);

        Address previousAddress = customer != null ? customer.getAddress() : null;
        try {
            executeTransaction(connection -> {
                if (saveAddressToProfile && customer != null) {
                    customer.setAddress(shippingAddress);
                    if (!userRepository.updateUser(customer, connection)) {
                        throw new IllegalStateException("Could not save the customer's shipping address.");
                    }
                }
                if (!orderRepository.addOrder(order, connection)) {
                    throw new IllegalStateException("Could not save order.");
                }
                for (CartItem item : cart.getItems()) {
                    int productId = item.getProduct().getProductId();
                    int quantity = item.getQuantity();
                    if (!productRepository.decrementStock(productId, quantity, connection)) {
                        throw new InsufficientStockException(String.format(
                                "Cannot place order: Insufficient stock for '%s' (ID #%d). Requested: %d",
                                item.getProduct().getName(), productId, quantity));
                    }
                }
                paymentRepository.save(new PaymentRecord(
                        order.getOrderId(),
                        persistedMethod,
                        null,
                        persistedReferenceId,
                        persistedPaymentStatus,
                        finalPayableTotal), connection);
                cartService.clearPersistedCart(cart, connection);
                return null;
            });
        } catch (InsufficientStockException | ProductNotFoundException | RuntimeException e) {
            if (saveAddressToProfile && customer != null) {
                customer.setAddress(previousAddress);
            }
            throw e;
        }

        paymentService.processPayment(payment, finalPayableTotal);
        if (customer != null) {
            customer.addOrderToHistory(order);
        }

        // g. Clear cart
        cartService.clearInMemory(cart);

        // h. Generate and return Invoice
        return new Invoice(order);
    }

    public Invoice placeOrder(Cart cart, String couponCode, String paymentMethod)
            throws EmptyCartException, InsufficientStockException, InvalidPaymentException, ProductNotFoundException {
        Address defaultAddress = (cart != null && cart.getOwner() != null) ? cart.getOwner().getAddress() : null;
        return placeOrder(cart, couponCode, paymentMethod, defaultAddress);
    }

    public PendingPayment startRazorpayCheckout(Cart cart, String couponCode, Address shippingAddress)
            throws EmptyCartException, InsufficientStockException, ProductNotFoundException {
        return startRazorpayCheckout(cart, couponCode, shippingAddress, false);
    }

    public PendingPayment startRazorpayCheckout(
            Cart cart, String couponCode, Address shippingAddress, boolean saveAddressToProfile)
            throws EmptyCartException, InsufficientStockException, ProductNotFoundException {
        cartService.validateNotEmpty(cart);
        validateShippingAddress(shippingAddress);

        Customer customer = cart.getOwner();
        if (customer == null || customer.getUserId() <= 0) {
            throw new IllegalArgumentException("Razorpay checkout requires a persisted customer.");
        }

        for (CartItem item : cart.getItems()) {
            int productId = item.getProduct().getProductId();
            if (!inventoryService.hasSufficientStock(productId, item.getQuantity())) {
                int available = inventoryService.getStockLevel(productId);
                throw new InsufficientStockException(String.format(
                        "Cannot place order: Insufficient stock for '%s' (ID #%d). Requested: %d, Available: %d",
                        item.getProduct().getName(), productId, item.getQuantity(), available));
            }
        }

        double subtotal = cartService.getTotal(cart);
        Discountable discountStrategy = discountService.resolveDiscount(couponCode);
        double finalPayableTotal = Math.max(0.0, subtotal - discountStrategy.calculateDiscount(subtotal));
        long amountInPaise = toPaise(finalPayableTotal);
        if (amountInPaise <= 0) {
            throw new IllegalArgumentException("Razorpay checkout amount must be greater than zero.");
        }

        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItem item : cart.getItems()) {
            orderItems.add(new OrderItem(item.getProduct(), item.getQuantity()));
        }
        Order order = new Order(customer, orderItems);
        order.setTotal(finalPayableTotal);
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.setShippingAddress(shippingAddress);

        Address previousAddress = customer.getAddress();
        CreatedPayment createdPayment;
        try {
            createdPayment = executeTransaction(connection -> {
                if (saveAddressToProfile) {
                    customer.setAddress(shippingAddress);
                    if (!userRepository.updateUser(customer, connection)) {
                        throw new IllegalStateException("Could not save the customer's shipping address.");
                    }
                }
                if (!orderRepository.addOrder(order, connection)) {
                    throw new IllegalStateException("Could not save pending Razorpay order.");
                }
                for (CartItem item : cart.getItems()) {
                    if (!productRepository.decrementStock(
                            item.getProduct().getProductId(), item.getQuantity(), connection)) {
                        throw new InsufficientStockException(String.format(
                                "Cannot reserve stock for '%s' (ID #%d). Requested: %d",
                                item.getProduct().getName(),
                                item.getProduct().getProductId(),
                                item.getQuantity()));
                    }
                }
                String referenceId = razorpayReferenceId(order.getOrderId());
                int paymentId = paymentRepository.save(new PaymentRecord(
                        order.getOrderId(),
                        PaymentRecord.Method.RAZORPAY,
                        null,
                        referenceId,
                        PaymentStatus.PENDING,
                        finalPayableTotal), connection);
                return new CreatedPayment(paymentId, referenceId);
            });
        } catch (InsufficientStockException | ProductNotFoundException | RuntimeException e) {
            if (saveAddressToProfile) {
                customer.setAddress(previousAddress);
            }
            throw e;
        }

        int paymentId = createdPayment.paymentId();
        String referenceId = createdPayment.referenceId();
        long requestedExpiry = Instant.now()
                .plus(RazorpayClient.LINK_EXPIRY_MINUTES, ChronoUnit.MINUTES)
                .getEpochSecond();
        RazorpayClient client;
        PaymentLink link;
        try {
            client = getRazorpayClient();
            link = client.createPaymentLink(
                    amountInPaise,
                    referenceId,
                    "EcomFlow Order #" + order.getOrderId(),
                    requestedExpiry);
            if (link.getShortUrl() == null || link.getShortUrl().isBlank()) {
                throw new PaymentGatewayException("Razorpay did not return a payment URL.");
            }
        } catch (PaymentGatewayException e) {
            bestEffortCancelPendingOrder(order.getOrderId(), paymentId, PaymentStatus.FAILED, e);
            throw e;
        }

        try {
            executePaymentFlowTransaction(connection -> {
                Order currentOrder = orderRepository.getOrderById(order.getOrderId(), connection);
                if (currentOrder == null || currentOrder.getStatus() != OrderStatus.PAYMENT_PENDING) {
                    throw new IllegalStateException(
                            "Order #" + order.getOrderId() + " is no longer awaiting payment.");
                }
                PaymentRecord currentPayment = findRazorpayPayment(order.getOrderId(), connection);
                if (currentPayment.getStatus() != PaymentStatus.PENDING
                        || !paymentRepository.updateRazorpayLinkId(paymentId, link.getId(), connection)) {
                    throw new IllegalStateException("Could not persist the Razorpay payment link.");
                }
                return null;
            });
        } catch (RuntimeException persistenceFailure) {
            try {
                client.cancelPaymentLink(link.getId());
            } catch (PaymentGatewayException cancellationFailure) {
                persistenceFailure.addSuppressed(cancellationFailure);
            }
            bestEffortCancelPendingOrder(
                    order.getOrderId(), paymentId, PaymentStatus.FAILED, persistenceFailure);
            throw persistenceFailure;
        }

        activeRazorpayCarts.put(order.getOrderId(), cart);
        long expiresAt = link.getExpireBy() > 0 ? link.getExpireBy() : requestedExpiry;
        return new PendingPayment(
                order.getOrderId(),
                paymentId,
                link.getId(),
                link.getShortUrl(),
                amountInPaise,
                Instant.ofEpochSecond(expiresAt));
    }

    public PaymentResult checkRazorpayPayment(int orderId) {
        PaymentRecord payment = findRazorpayPayment(orderId);
        if (payment.getRazorpayLinkId() == null) {
            return pendingResult(payment, "Razorpay payment link is not available yet.");
        }

        PaymentLink link;
        try {
            link = getRazorpayClient().fetchPaymentLink(payment.getRazorpayLinkId());
        } catch (PaymentGatewayException e) {
            if (isNetworkTimeout(e)) {
                return pendingResult(payment, NETWORK_TIMEOUT_MESSAGE);
            }
            throw e;
        }

        String status = link.getStatus().toLowerCase(Locale.ROOT);
        if ("paid".equals(status)) {
            PaymentResult result = verifyPaidRazorpayLink(orderId, link);
            if (result.getStatus() == PaymentResult.Status.SUCCESS) {
                cartService.clearInMemory(activeRazorpayCarts.remove(orderId));
            }
            return result;
        }
        if ("expired".equals(status)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.EXPIRED);
        }
        if ("cancelled".equals(status)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.CANCELLED);
        }
        return pendingResult(payment, "Razorpay payment is still pending.");
    }

    public PaymentResult cancelRazorpayCheckout(int orderId) {
        PaymentRecord payment = findRazorpayPayment(orderId);
        String linkId = payment.getRazorpayLinkId();
        if (linkId == null) {
            return finishRazorpayCancellation(orderId, PaymentStatus.CANCELLED);
        }

        RazorpayClient client = getRazorpayClient();
        PaymentLink link;
        try {
            link = client.cancelPaymentLink(linkId);
        } catch (PaymentGatewayException cancellationError) {
            try {
                link = client.fetchPaymentLink(linkId);
            } catch (PaymentGatewayException fetchError) {
                cancellationError.addSuppressed(fetchError);
                throw cancellationError;
            }
            String fetchedStatus = link.getStatus().toLowerCase(Locale.ROOT);
            if (!"paid".equals(fetchedStatus)
                    && !"cancelled".equals(fetchedStatus)
                    && !"expired".equals(fetchedStatus)) {
                throw cancellationError;
            }
        }

        String status = link.getStatus().toLowerCase(Locale.ROOT);
        if ("paid".equals(status)) {
            return checkRazorpayPayment(orderId);
        }
        if ("cancelled".equals(status)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.CANCELLED);
        }
        if ("expired".equals(status)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.EXPIRED);
        }

        PaymentLink verified = client.fetchPaymentLink(linkId);
        String verifiedStatus = verified.getStatus().toLowerCase(Locale.ROOT);
        if ("paid".equals(verifiedStatus)) {
            return checkRazorpayPayment(orderId);
        }
        if ("cancelled".equals(verifiedStatus)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.CANCELLED);
        }
        if ("expired".equals(verifiedStatus)) {
            return finishRazorpayCancellation(orderId, PaymentStatus.EXPIRED);
        }
        throw new PaymentGatewayException(
                "Razorpay has not confirmed cancellation; the order remains PAYMENT_PENDING.");
    }

    public void cleanupStalePendingPayments() {
        for (PaymentRecord payment : paymentRepository.findPendingOlderThan(25)) {
            if (payment.getMethod() != PaymentRecord.Method.RAZORPAY) {
                continue;
            }
            try {
                PaymentResult result = checkRazorpayPayment(payment.getOrderId());
                if (result.getStatus() == PaymentResult.Status.PENDING
                        && !NETWORK_TIMEOUT_MESSAGE.equals(result.getMessage())) {
                    cancelRazorpayCheckout(payment.getOrderId());
                }
            } catch (PaymentGatewayException e) {
                System.err.printf(
                        "Could not clean stale Razorpay attempt for order #%d: %s%n",
                        payment.getOrderId(),
                        e.getMessage());
            }
        }
    }

    private PaymentResult verifyPaidRazorpayLink(int orderId, PaymentLink link) {
        return executePaymentFlowTransaction(connection -> {
            Order order = orderRepository.getOrderById(orderId, connection);
            if (order == null) {
                throw new IllegalArgumentException("Cannot verify payment: Order #" + orderId + " was not found.");
            }
            PaymentRecord currentPayment = findRazorpayPayment(orderId, connection);

            if (order.getStatus() == OrderStatus.CANCELLED) {
                if (currentPayment.getStatus() != PaymentStatus.PAID_AFTER_CANCEL) {
                    paymentRepository.updateStatus(
                            currentPayment.getPaymentId(), PaymentStatus.PAID_AFTER_CANCEL, connection);
                    System.err.printf(
                            "REFUND NEEDED: Razorpay reported payment for cancelled order #%d "
                                    + "(payment #%d, link %s).%n",
                            orderId, currentPayment.getPaymentId(), link.getId());
                }
                return failedResult(currentPayment, link.getId(),
                        "Payment arrived after the order was cancelled; refund is needed.");
            }

            if (currentPayment.getStatus() == PaymentStatus.SUCCESS) {
                return successResult(currentPayment, link.getId(), order);
            }

            if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
                return failedResult(currentPayment, link.getId(),
                        "The order is no longer awaiting Razorpay payment.");
            }

            long expectedAmount = toPaise(currentPayment.getAmount());
            if (link.getAmountPaid() != expectedAmount) {
                cancelPendingOrderWithinTransaction(order, currentPayment, PaymentStatus.FAILED, connection);
                System.err.printf(
                        "REFUND NEEDED: Razorpay payment amount mismatch for order #%d "
                                + "(expected %d paise, received %d paise; payment #%d, link %s).%n",
                        orderId, expectedAmount, link.getAmountPaid(), currentPayment.getPaymentId(), link.getId());
                return failedResult(currentPayment, link.getId(),
                        "Razorpay reported a paid amount that does not match the order; refund is needed.");
            }

            if (!orderRepository.updateStatus(orderId, OrderStatus.PLACED, connection)) {
                throw new IllegalStateException("Could not confirm order #" + orderId + ".");
            }
            if (!paymentRepository.updateStatus(
                    currentPayment.getPaymentId(), PaymentStatus.SUCCESS, connection)) {
                throw new IllegalStateException("Could not mark payment #" + currentPayment.getPaymentId() + " successful.");
            }
            if (order.getCustomer() != null) {
                cartService.clearPersistedCartForUser(order.getCustomer().getUserId(), connection);
            }
            order.setStatus(OrderStatus.PLACED);
            return successResult(currentPayment, link.getId(), order);
        });
    }

    private PaymentResult finishRazorpayCancellation(int orderId, PaymentStatus paymentStatus) {
        PaymentResult result = executePaymentFlowTransaction(connection -> {
            Order order = orderRepository.getOrderById(orderId, connection);
            if (order == null) {
                throw new IllegalArgumentException("Cannot cancel: Order #" + orderId + " was not found.");
            }
            PaymentRecord currentPayment = findRazorpayPayment(orderId, connection);

            if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
                cancelPendingOrderWithinTransaction(order, currentPayment, paymentStatus, connection);
                return failedResult(currentPayment, currentPayment.getRazorpayLinkId(),
                        "Razorpay checkout was cancelled.");
            }
            if (order.getStatus() == OrderStatus.CANCELLED) {
                if (currentPayment.getStatus() == PaymentStatus.PENDING) {
                    paymentRepository.updateStatus(currentPayment.getPaymentId(), paymentStatus, connection);
                }
                return failedResult(currentPayment, currentPayment.getRazorpayLinkId(),
                        "Order #" + orderId + " is already cancelled.");
            }
            if (currentPayment.getStatus() == PaymentStatus.SUCCESS) {
                return successResult(currentPayment, currentPayment.getRazorpayLinkId(), order);
            }
            return failedResult(currentPayment, currentPayment.getRazorpayLinkId(),
                    "Order #" + orderId + " is no longer awaiting payment.");
        });
        if (result.getStatus() != PaymentResult.Status.SUCCESS) {
            activeRazorpayCarts.remove(orderId);
        }
        return result;
    }

    private void cancelPendingOrder(int orderId, int paymentId, PaymentStatus paymentStatus) {
        executePaymentFlowTransaction(connection -> {
            Order order = orderRepository.getOrderById(orderId, connection);
            if (order == null) {
                throw new IllegalArgumentException("Cannot cancel: Order #" + orderId + " was not found.");
            }
            PaymentRecord payment = findRazorpayPayment(orderId, connection);
            if (payment.getPaymentId() != paymentId) {
                throw new IllegalStateException("Payment record no longer matches order #" + orderId + ".");
            }
            if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
                cancelPendingOrderWithinTransaction(order, payment, paymentStatus, connection);
            }
            return null;
        });
        activeRazorpayCarts.remove(orderId);
    }

    private void bestEffortCancelPendingOrder(
            int orderId, int paymentId, PaymentStatus paymentStatus, RuntimeException originalFailure) {
        try {
            cancelPendingOrder(orderId, paymentId, paymentStatus);
        } catch (RuntimeException cleanupFailure) {
            originalFailure.addSuppressed(cleanupFailure);
        }
    }

    private <T> T executePaymentFlowTransaction(TransactionWork<T> work) {
        try {
            return executeTransaction(work);
        } catch (InsufficientStockException | ProductNotFoundException e) {
            throw new IllegalStateException("Could not complete the Razorpay order transaction.", e);
        }
    }

    private void cancelPendingOrderWithinTransaction(
            Order order, PaymentRecord payment, PaymentStatus paymentStatus, Connection connection)
            throws InsufficientStockException, ProductNotFoundException {
        for (OrderItem item : order.getItems()) {
            if (!productRepository.restoreStock(item.getProductId(), item.getQuantity(), connection)) {
                throw new ProductNotFoundException(
                        "Cannot restore inventory: Product ID #" + item.getProductId() + " does not exist.");
            }
        }
        if (!orderRepository.updateStatus(order.getOrderId(), OrderStatus.CANCELLED, connection)) {
            throw new IllegalStateException("Could not cancel order #" + order.getOrderId() + ".");
        }
        if (!paymentRepository.updateStatus(payment.getPaymentId(), paymentStatus, connection)) {
            throw new IllegalStateException("Could not update payment #" + payment.getPaymentId() + ".");
        }
        order.setStatus(OrderStatus.CANCELLED);
    }

    private PaymentRecord findRazorpayPayment(int orderId) {
        List<PaymentRecord> payments = paymentRepository.findByOrderId(orderId);
        for (int index = payments.size() - 1; index >= 0; index--) {
            PaymentRecord payment = payments.get(index);
            if (payment.getMethod() == PaymentRecord.Method.RAZORPAY) {
                return payment;
            }
        }
        throw new IllegalArgumentException("No Razorpay payment record exists for order #" + orderId + ".");
    }

    private PaymentRecord findRazorpayPayment(int orderId, Connection connection) {
        List<PaymentRecord> payments = paymentRepository.findByOrderId(orderId, connection);
        for (int index = payments.size() - 1; index >= 0; index--) {
            PaymentRecord payment = payments.get(index);
            if (payment.getMethod() == PaymentRecord.Method.RAZORPAY) {
                return payment;
            }
        }
        throw new IllegalArgumentException("No Razorpay payment record exists for order #" + orderId + ".");
    }

    private PaymentResult pendingResult(PaymentRecord payment, String message) {
        return new PaymentResult(
                PaymentResult.Status.PENDING,
                payment.getReferenceId(),
                message,
                payment.getRazorpayLinkId(),
                null);
    }

    private PaymentResult failedResult(PaymentRecord payment, String linkId, String message) {
        return new PaymentResult(
                PaymentResult.Status.FAILED,
                payment.getReferenceId(),
                message,
                linkId,
                null);
    }

    private PaymentResult successResult(PaymentRecord payment, String linkId, Order order) {
        return new PaymentResult(
                PaymentResult.Status.SUCCESS,
                payment.getReferenceId(),
                "Razorpay payment verified and order placed.",
                linkId,
                null,
                new Invoice(order));
    }

    private RazorpayClient getRazorpayClient() {
        RazorpayClient current = razorpayClient;
        if (current == null) {
            synchronized (this) {
                current = razorpayClient;
                if (current == null) {
                    current = new RazorpayClient();
                    razorpayClient = current;
                }
            }
        }
        return current;
    }

    private static long toPaise(double amount) {
        return BigDecimal.valueOf(amount)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    private static String razorpayReferenceId(int orderId) {
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        return "ecf-" + orderId + "-" + token;
    }

    private record CreatedPayment(int paymentId, String referenceId) {
    }

    private static boolean isNetworkTimeout(PaymentGatewayException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof HttpTimeoutException || cause instanceof java.net.SocketTimeoutException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private static PaymentRecord.Method methodFor(Payment payment) {
        if (payment instanceof UPIPayment) {
            return PaymentRecord.Method.UPI;
        }
        if (payment instanceof CardPayment) {
            return PaymentRecord.Method.CARD;
        }
        if (payment instanceof CashOnDelivery) {
            return PaymentRecord.Method.COD;
        }
        throw new IllegalArgumentException("Unsupported payment strategy: " + payment.getClass().getName());
    }

    private static void validateShippingAddress(Address shippingAddress) {
        if (shippingAddress == null || !shippingAddress.isComplete()) {
            throw new IllegalArgumentException(
                    "A complete shipping address with a valid pincode is required to place an order.");
        }
    }

    /**
     * Cancels an order and restores deducted stock levels unless the order was already DELIVERED.
     */
    public void cancelOrder(int orderId) throws ProductNotFoundException {
        boolean cancelled;
        try {
            cancelled = executeTransaction(connection -> {
                Order order = orderRepository.getOrderById(orderId, connection);
                if (order == null) {
                    throw new IllegalArgumentException("Cannot cancel: Order #" + orderId + " not found.");
                }
                if (order.getStatus() == OrderStatus.DELIVERED) {
                    throw new IllegalStateException(
                            "Cannot cancel Order #" + orderId + " because it has already been DELIVERED.");
                }
                if (order.getStatus() == OrderStatus.CANCELLED) {
                    return false;
                }
                if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
                    throw new IllegalStateException(
                            "Use cancelRazorpayCheckout to cancel an order while Razorpay payment is pending.");
                }

                for (OrderItem item : order.getItems()) {
                    if (!productRepository.restoreStock(item.getProductId(), item.getQuantity(), connection)) {
                        throw new ProductNotFoundException(
                                "Cannot restore inventory: Product ID #" + item.getProductId() + " does not exist.");
                    }
                }
                if (!orderRepository.updateStatus(orderId, OrderStatus.CANCELLED, connection)) {
                    throw new IllegalArgumentException("Cannot cancel: Order #" + orderId + " not found.");
                }
                return true;
            });
        } catch (InsufficientStockException e) {
            throw new IllegalStateException("Unexpected stock deduction failure while cancelling an order.", e);
        }
        if (!cancelled) {
            System.out.println("Order #" + orderId + " is already CANCELLED.");
            return;
        }

        System.out.println("Order #" + orderId + " has been successfully CANCELLED.");
        System.out.println("Successfully restored inventory for Order #" + orderId + " items.");
    }

    public void updateOrderStatus(int orderId, OrderStatus newStatus) {
        if (newStatus == OrderStatus.PAYMENT_PENDING) {
            throw new IllegalArgumentException("PAYMENT_PENDING is managed by the payment flow and cannot be set manually.");
        }
        Order order = orderRepository.getOrderById(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Cannot update status: Order #" + orderId + " not found.");
        }
        if (order.getStatus() == OrderStatus.PAYMENT_PENDING) {
            throw new IllegalStateException(
                    "A PAYMENT_PENDING order can only be changed by verified payment or Razorpay cancellation.");
        }
        if (order.getStatus() == OrderStatus.DELIVERED && newStatus != OrderStatus.DELIVERED) {
            throw new IllegalStateException("Cannot transition order #" + orderId + " out of terminal DELIVERED status.");
        }
        if (order.getStatus() == OrderStatus.CANCELLED && newStatus != OrderStatus.CANCELLED) {
            throw new IllegalStateException("Cannot transition order #" + orderId + " out of terminal CANCELLED status.");
        }
        if (!orderRepository.updateStatus(orderId, newStatus)) {
            throw new IllegalArgumentException("Cannot update status: Order #" + orderId + " not found.");
        }
        System.out.println("Order #" + orderId + " status updated to " + newStatus);
    }

    public Order getOrderById(int orderId) {
        return orderRepository.getOrderById(orderId);
    }

    public List<Order> getAllOrders() {
        return orderRepository.getAllOrders();
    }

    @FunctionalInterface
    private interface TransactionWork<T> {
        T execute(Connection connection) throws SQLException, InsufficientStockException, ProductNotFoundException;
    }

    private <T> T executeTransaction(TransactionWork<T> work)
            throws InsufficientStockException, ProductNotFoundException {
        try (Connection connection = DBConnection.get()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            Exception failure = null;
            try {
                connection.setAutoCommit(false);
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | InsufficientStockException | ProductNotFoundException | RuntimeException e) {
                failure = e;
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                if (e instanceof SQLException sqlException) {
                    throw new DataAccessException("Database transaction failed: " + sqlException.getMessage(), sqlException);
                }
                throw e;
            } finally {
                try {
                    connection.setAutoCommit(originalAutoCommit);
                } catch (SQLException restoreFailure) {
                    if (failure != null) {
                        failure.addSuppressed(restoreFailure);
                    } else {
                        throw new DataAccessException("Could not restore connection auto-commit.", restoreFailure);
                    }
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not manage database transaction: " + e.getMessage(), e);
        }
    }
}
