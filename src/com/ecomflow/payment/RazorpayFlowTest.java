package com.ecomflow.payment;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.model.Address;
import com.ecomflow.model.Cart;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Order;
import com.ecomflow.model.Product;
import com.ecomflow.repository.CategoryRepository;
import com.ecomflow.repository.DbInitializer;
import com.ecomflow.repository.JdbcCategoryRepository;
import com.ecomflow.repository.JdbcOrderRepository;
import com.ecomflow.repository.JdbcPaymentRepository;
import com.ecomflow.repository.JdbcProductRepository;
import com.ecomflow.repository.JdbcUserRepository;
import com.ecomflow.repository.OrderRepository;
import com.ecomflow.repository.PaymentRepository;
import com.ecomflow.repository.ProductRepository;
import com.ecomflow.repository.UserRepository;
import com.ecomflow.service.CartService;
import com.ecomflow.service.DiscountService;
import com.ecomflow.service.InventoryService;
import com.ecomflow.service.OrderService;
import com.ecomflow.service.PaymentService;

public final class RazorpayFlowTest {
    private static final Duration MAX_WAIT = Duration.ofMinutes(3);
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(5);

    private RazorpayFlowTest() {
    }

    public static void main(String[] args) throws Exception {
        DbInitializer.init();

        CategoryRepository categoryRepository = new JdbcCategoryRepository();
        UserRepository userRepository = new JdbcUserRepository();
        ProductRepository productRepository = new JdbcProductRepository(categoryRepository);
        OrderRepository orderRepository = new JdbcOrderRepository(userRepository);
        PaymentRepository paymentRepository = new JdbcPaymentRepository();
        CartService cartService = new CartService();
        OrderService orderService = new OrderService(
                orderRepository,
                productRepository,
                userRepository,
                cartService,
                new DiscountService(),
                new PaymentService(),
                new InventoryService(productRepository),
                paymentRepository);

        Product product = productRepository.getAllProducts().stream()
                .filter(candidate -> candidate.getStock() > 0)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No in-stock demo product exists. Start the app once to seed products."));
        int initialStock = product.getStock();
        System.out.println("Product ID: " + product.getProductId());
        Address address = new Address("100 Test Street", "Mumbai", "Maharashtra", "400001", "India");
        Customer customer = new Customer(
                "Razorpay Flow Test",
                "razorpay-flow-" + UUID.randomUUID() + "@example.com",
                "test-only-password",
                "+91 9000000000",
                address);
        if (!userRepository.addUser(customer)) {
            throw new IllegalStateException("Could not create the Razorpay flow test customer.");
        }

        Cart cart = new Cart(customer);
        cartService.addItem(cart, product, 1);
        PendingPayment pendingPayment = orderService.startRazorpayCheckout(cart, null, address);
        System.out.println("Payment URL: " + pendingPayment.getShortUrl());
        System.out.println("Order ID: " + pendingPayment.getOrderId());
        System.out.println("Payment ID: " + pendingPayment.getPaymentId());

        PaymentResult result = null;
        long deadline = System.nanoTime() + MAX_WAIT.toNanos();
        boolean interrupted = false;
        while (System.nanoTime() < deadline) {
            long remainingNanos = deadline - System.nanoTime();
            long sleepMillis = Math.min(POLL_INTERVAL.toMillis(),
                    Math.max(1, TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException e) {
                interrupted = true;
                break;
            }
            result = orderService.checkRazorpayPayment(pendingPayment.getOrderId());
            System.out.println("Payment status: " + result.getStatus() + " - " + result.getMessage());
            if (result.getStatus() != PaymentResult.Status.PENDING) {
                break;
            }
        }

        if (result == null || result.getStatus() == PaymentResult.Status.PENDING) {
            result = orderService.cancelRazorpayCheckout(pendingPayment.getOrderId());
            System.out.println("Final payment status: " + result.getStatus());
        }

        Order order = orderService.getOrderById(pendingPayment.getOrderId());
        Product updatedProduct = productRepository.getProductById(product.getProductId());
        System.out.println("Final order status: " + (order == null ? "NOT FOUND" : order.getStatus()));
        if (updatedProduct == null) {
            throw new IllegalStateException("Test product was removed while the flow test was running.");
        }
        System.out.printf("Stock before: %d; stock after: %d%n", initialStock, updatedProduct.getStock());
        if (order != null && order.getStatus() != OrderStatus.PLACED
                && order.getStatus() != OrderStatus.CANCELLED) {
            throw new IllegalStateException("Unexpected final order status: " + order.getStatus());
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

}
