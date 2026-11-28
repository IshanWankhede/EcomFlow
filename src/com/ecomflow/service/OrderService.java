package com.ecomflow.service;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.exceptions.EmptyCartException;
import com.ecomflow.exceptions.InsufficientStockException;
import com.ecomflow.exceptions.InvalidPaymentException;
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
import com.ecomflow.repository.DBConnection;
import com.ecomflow.repository.OrderRepository;
import com.ecomflow.repository.ProductRepository;
import com.ecomflow.repository.UserRepository;

public class OrderService {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CartService cartService;
    private final DiscountService discountService;
    private final PaymentService paymentService;
    private final InventoryService inventoryService;

    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        UserRepository userRepository,
                        CartService cartService,
                        DiscountService discountService,
                        PaymentService paymentService,
                        InventoryService inventoryService) {
        if (orderRepository == null || productRepository == null || userRepository == null || cartService == null ||
            discountService == null || paymentService == null || inventoryService == null) {
            throw new IllegalArgumentException("Dependencies for OrderService cannot be null.");
        }
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.cartService = cartService;
        this.discountService = discountService;
        this.paymentService = paymentService;
        this.inventoryService = inventoryService;
    }

    /**
     * Orchestrates the complete checkout sequence with atomic inventory deduction and immutable snapshots.
     */
    public Invoice placeOrder(Cart cart, String couponCode, String paymentMethod, Address shippingAddress)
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

        // Snapshot effective prices so subtype discounts are frozen into the order.
        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItem item : cart.getItems()) {
            orderItems.add(new OrderItem(item.getProduct(), item.getQuantity()));
        }

        // Create Order and freeze final payable total
        Order order = new Order(customer, orderItems);
        order.setTotal(finalPayableTotal);

        Address previousAddress = customer != null ? customer.getAddress() : null;
        try {
            executeTransaction(connection -> {
                if (customer != null) {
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
                return null;
            });
        } catch (InsufficientStockException | ProductNotFoundException | RuntimeException e) {
            if (customer != null) {
                customer.setAddress(previousAddress);
            }
            throw e;
        }

        paymentService.processPayment(payment, finalPayableTotal);
        if (customer != null) {
            customer.addOrderToHistory(order);
        }

        // g. Clear cart
        cartService.clearCart(cart);

        // h. Generate and return Invoice
        return new Invoice(order);
    }

    public Invoice placeOrder(Cart cart, String couponCode, String paymentMethod)
            throws EmptyCartException, InsufficientStockException, InvalidPaymentException, ProductNotFoundException {
        Address defaultAddress = (cart != null && cart.getOwner() != null) ? cart.getOwner().getAddress() : null;
        return placeOrder(cart, couponCode, paymentMethod, defaultAddress);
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
        Order order = orderRepository.getOrderById(orderId);
        if (order == null) {
            throw new IllegalArgumentException("Cannot update status: Order #" + orderId + " not found.");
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
