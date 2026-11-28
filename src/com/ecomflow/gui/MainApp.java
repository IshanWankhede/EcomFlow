package com.ecomflow.gui;

import java.io.File;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import com.ecomflow.model.Admin;
import com.ecomflow.model.Category;
import com.ecomflow.model.Clothing;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Electronics;
import com.ecomflow.model.Grocery;
import com.ecomflow.model.Product;
import com.ecomflow.model.User;
import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.exceptions.PaymentGatewayException;
import com.ecomflow.repository.CategoryRepository;
import com.ecomflow.repository.JdbcCategoryRepository;
import com.ecomflow.repository.JdbcCartRepository;
import com.ecomflow.repository.JdbcOrderRepository;
import com.ecomflow.repository.JdbcPaymentRepository;
import com.ecomflow.repository.JdbcProductRepository;
import com.ecomflow.repository.JdbcUserRepository;
import com.ecomflow.repository.DbInitializer;
import com.ecomflow.repository.OrderRepository;
import com.ecomflow.repository.PaymentRepository;
import com.ecomflow.repository.ProductRepository;
import com.ecomflow.repository.UserRepository;
import com.ecomflow.service.AdminService;
import com.ecomflow.service.AuthenticationService;
import com.ecomflow.service.CartService;
import com.ecomflow.service.CustomerService;
import com.ecomflow.service.DiscountService;
import com.ecomflow.service.InventoryService;
import com.ecomflow.service.OrderService;
import com.ecomflow.service.PaymentService;
import com.ecomflow.service.ProductService;

import javafx.animation.FadeTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

public class MainApp extends Application {
    private Stage primaryStage;
    private Scene mainScene;
    private Runnable pendingPaymentCloseHandler;
    private boolean closeAfterPendingPaymentCancellation;

    // Core System Singletons
    private UserRepository userRepository;
    private ProductRepository productRepository;
    private CategoryRepository categoryRepository;
    private OrderRepository orderRepository;
    private PaymentRepository paymentRepository;
    private AuthenticationService authService;
    private ProductService productService;
    private InventoryService inventoryService;
    private CartService cartService;
    private DiscountService discountService;
    private PaymentService paymentService;
    private OrderService orderService;
    private CustomerService customerService;
    private AdminService adminService;
    private String startupError;

    @Override
    public void init() {
        try {
            DbInitializer.init();

            this.categoryRepository = new JdbcCategoryRepository();
            this.productRepository = new JdbcProductRepository(categoryRepository);
            this.cartService = new CartService(
                    new JdbcCartRepository(), productRepository);
            this.userRepository = new JdbcUserRepository(cartService);
            this.orderRepository = new JdbcOrderRepository(userRepository);
            this.paymentRepository = new JdbcPaymentRepository();
            this.authService = new AuthenticationService(userRepository);
            this.productService = new ProductService(productRepository);
            this.inventoryService = new InventoryService(productRepository);
            this.discountService = new DiscountService();
            this.paymentService = new PaymentService();
            this.orderService = new OrderService(
                    orderRepository, productRepository, userRepository, cartService, discountService,
                    paymentService, inventoryService, paymentRepository);
            this.customerService = new CustomerService(orderRepository, userRepository);
            this.adminService = new AdminService(
                    userRepository, productRepository, orderRepository, orderService, inventoryService);

            loadCustomFonts();
            seedInitialData();
            startStalePaymentCleanup();
        } catch (DataAccessException e) {
            startupError = e.getMessage();
        } catch (IllegalStateException e) {
            startupError = e.getMessage();
        }
    }

    private void startStalePaymentCleanup() {
        Thread cleanupThread = new Thread(() -> {
            try {
                orderService.cleanupStalePendingPayments();
            } catch (PaymentGatewayException | DataAccessException e) {
                System.err.println("Stale Razorpay payment cleanup skipped: " + e.getMessage());
            }
        }, "razorpay-stale-payment-cleanup");
        cleanupThread.setDaemon(true);
        cleanupThread.start();
    }

    private void loadCustomFonts() {
        String[] fontResources = {
            "/fonts/Sora-Regular.ttf",
            "/fonts/Sora-Bold.ttf",
            "/fonts/Sora-SemiBold.ttf",
            "/fonts/Sora-Variable.ttf",
            "/fonts/SpaceGrotesk-Regular.ttf",
            "/fonts/SpaceGrotesk-Medium.ttf",
            "/fonts/SpaceGrotesk-Bold.ttf"
        };
        for (String resPath : fontResources) {
            try {
                var stream = getClass().getResourceAsStream(resPath);
                if (stream != null) {
                    javafx.scene.text.Font.loadFont(stream, 14);
                } else {
                    File file = new File("resources" + resPath);
                    if (file.exists()) {
                        try (var fis = new java.io.FileInputStream(file)) {
                            javafx.scene.text.Font.loadFont(fis, 14);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void seedInitialData() {
        if (!userRepository.isEmailTaken("admin@ecomflow.com")) {
            String adminPassword = System.getenv("ADMIN_PASSWORD");
            if (adminPassword == null || adminPassword.isBlank()) {
                throw new IllegalStateException(
                        "Set ADMIN_PASSWORD before the first launch to create the demo admin account.");
            }
            authService.registerAdmin(
                    "System Administrator", "admin@ecomflow.com", adminPassword, "+91 9123456780");
        }

        Category catElectronics = getOrCreateCategory("Electronics");
        Category catClothing = getOrCreateCategory("Apparel");
        Category catGrocery = getOrCreateCategory("Groceries");
        Category catHome = getOrCreateCategory("Home & Living");
        Category catAccessories = getOrCreateCategory("Accessories");

        Set<String> existingProducts = new HashSet<>();
        for (Product product : productService.getAllProducts()) {
            existingProducts.add(normalize(product.getName()));
        }

        addProductIfMissing(existingProducts, new Electronics("Noise-Cancelling Headphones", 199.99, 15,
                catElectronics, "SoundMax", 24,
                "https://images.unsplash.com/photo-1505740420928-5e560c06d30e?w=400&q=80"));
        addProductIfMissing(existingProducts, new Electronics("Pro Smartphone 5G", 799.99, 12,
                catElectronics, "ApexMobile", 12,
                "https://images.unsplash.com/photo-1511707171634-5f897ff02aa9?w=400&q=80"));
        addProductIfMissing(existingProducts, new Electronics("Ultra Slim Laptop 16\"", 1299.99, 8,
                catElectronics, "ProTech", 36,
                "https://images.unsplash.com/photo-1496181133206-80ce9b88a853?w=400&q=80"));
        addProductIfMissing(existingProducts, new Electronics("Smart Fitness Watch Pro", 149.99, 20,
                catElectronics, "PulseTech", 18,
                "https://images.unsplash.com/photo-1523275335684-37898b6baf30?w=400&q=80"));
        addProductIfMissing(existingProducts, new Electronics("Mirrorless 4K Camera", 899.99, 10,
                catElectronics, "Optix", 24,
                "https://images.unsplash.com/photo-1516035069371-29a1b244cc32?w=400&q=80"));
        addProductIfMissing(existingProducts, new Electronics("True Wireless Earbuds ANC", 79.99, 35,
                catElectronics, "AcousticAir", 12,
                "https://images.unsplash.com/photo-1590658268037-6bf12165a8df?w=400&q=80"));

        addProductIfMissing(existingProducts, new Clothing("Classic Cotton T-Shirt", 24.99, 50,
                catClothing, "M", "100% Cotton",
                "https://images.unsplash.com/photo-1521572267360-ee0c2909d518?w=400&q=80"));
        addProductIfMissing(existingProducts, new Clothing("Winter Fleece Jacket", 89.99, 35,
                catClothing, "L", "Polyester",
                "https://images.unsplash.com/photo-1551028719-00167b16eac5?w=400&q=80"));
        addProductIfMissing(existingProducts, new Clothing("Slim Fit Denim Jeans", 69.99, 40,
                catClothing, "32", "Denim",
                "https://images.unsplash.com/photo-1542272604-780c96856592?w=400&q=80"));
        addProductIfMissing(existingProducts, new Clothing("Urban Streetwear Hoodie", 54.99, 28,
                catClothing, "XL", "Fleece Cotton",
                "https://images.unsplash.com/photo-1556905055-8f358a7a47b2?w=400&q=80"));
        addProductIfMissing(existingProducts, new Clothing("Performance Running Sneakers", 119.99, 22,
                catClothing, "10", "Breathable Mesh",
                "https://images.unsplash.com/photo-1542291026-7eec264c27ff?w=400&q=80"));

        addProductIfMissing(existingProducts, new Grocery("Organic Almond Milk 1L", 4.99, 30,
                catGrocery, LocalDate.now().plusDays(10),
                "https://images.unsplash.com/photo-1563636619-e9143da7973b?w=400&q=80"));
        addProductIfMissing(existingProducts, new Grocery("Royal Basmati Rice 5 kg", 18.50, 45,
                catGrocery, LocalDate.now().plusMonths(6),
                "https://images.unsplash.com/photo-1586201375761-83865001e31c?w=400&q=80"));
        addProductIfMissing(existingProducts, new Grocery("Artisan Coffee Beans 500g", 14.99, 25,
                catGrocery, LocalDate.now().plusMonths(4),
                "https://images.unsplash.com/photo-1559056199-641a0ac8b55e?w=400&q=80"));
        addProductIfMissing(existingProducts, new Grocery("Pure Raw Mountain Honey 500g", 12.50, 20,
                catGrocery, LocalDate.now().plusMonths(12),
                "https://images.unsplash.com/photo-1587049352846-4a222e784d38?w=400&q=80"));
        addProductIfMissing(existingProducts, new Grocery("Extra Virgin Olive Oil 750ml", 16.99, 18,
                catGrocery, LocalDate.now().plusMonths(8),
                "https://images.unsplash.com/photo-1474979266404-7eaacbcd87c5?w=400&q=80"));

        addProductIfMissing(existingProducts, new Electronics("Ceramic Aroma Diffuser", 39.99, 16,
                catHome, "AromaGlow", 12,
                "https://images.unsplash.com/photo-1608571423902-eed4a5ad8108?w=400&q=80"));
        addProductIfMissing(existingProducts, new Clothing("Polarized Classic Sunglasses", 45.00, 30,
                catAccessories, "Standard", "Polycarbonate",
                "https://images.unsplash.com/photo-1511499767150-a48a237f0083?w=400&q=80"));
    }

    private Category getOrCreateCategory(String name) {
        for (Category category : categoryRepository.getAllCategories()) {
            if (category.getName().equalsIgnoreCase(name)) {
                return category;
            }
        }
        Category category = new Category(name);
        if (!categoryRepository.addCategory(category)) {
            throw new IllegalStateException("Could not seed category: " + name);
        }
        return category;
    }

    private void addProductIfMissing(Set<String> existingProducts, Product product) {
        if (existingProducts.add(normalize(product.getName()))) {
            productService.addProduct(product);
        }
    }

    private static String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public void start(Stage stage) {
        if (startupError != null) {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Database Startup Error");
            alert.setHeaderText("EcomFlow could not start");
            alert.setContentText(
                    startupError
                            + "\n\nCheck DB_URL, DB_USER, and DB_PASS. Confirm PostgreSQL is running "
                            + "and the configured database exists.");
            alert.showAndWait();
            Platform.exit();
            return;
        }

        this.primaryStage = stage;
        this.primaryStage.setTitle("EcomFlow — Smart E-Commerce Management System");
        this.primaryStage.setMinWidth(960);
        this.primaryStage.setMinHeight(640);
        this.primaryStage.setOnCloseRequest(event -> {
            if (pendingPaymentCloseHandler != null && !closeAfterPendingPaymentCancellation) {
                event.consume();
                pendingPaymentCloseHandler.run();
            }
        });

        showLandingView();
        this.primaryStage.show();
    }

    public void setPendingPaymentCloseHandler(Runnable closeHandler) {
        pendingPaymentCloseHandler = closeHandler;
    }

    public void clearPendingPaymentCloseHandler() {
        pendingPaymentCloseHandler = null;
    }

    public void closeAfterPendingPaymentCancellation() {
        closeAfterPendingPaymentCancellation = true;
        pendingPaymentCloseHandler = null;
        if (primaryStage != null) {
            primaryStage.close();
        }
    }

    public void switchSceneWithFade(Parent newRoot) {
        if (mainScene == null) {
            newRoot.setOpacity(0.0);
            mainScene = new Scene(newRoot, 1000, 680);
            applyStyles(mainScene);
            primaryStage.setScene(mainScene);

            FadeTransition fadeIn = new FadeTransition(Duration.millis(200), newRoot);
            fadeIn.setFromValue(0.0);
            fadeIn.setToValue(1.0);
            fadeIn.play();
        } else {
            Parent currentRoot = mainScene.getRoot();
            if (currentRoot == null || currentRoot == newRoot) {
                mainScene.setRoot(newRoot);
                return;
            }

            FadeTransition fadeOut = new FadeTransition(Duration.millis(150), currentRoot);
            fadeOut.setFromValue(1.0);
            fadeOut.setToValue(0.0);
            fadeOut.setOnFinished(e -> {
                newRoot.setOpacity(0.0);
                mainScene.setRoot(newRoot);

                FadeTransition fadeIn = new FadeTransition(Duration.millis(200), newRoot);
                fadeIn.setFromValue(0.0);
                fadeIn.setToValue(1.0);
                fadeIn.play();
            });
            fadeOut.play();
        }
    }

    public void setRoot(Parent rootNode) {
        switchSceneWithFade(rootNode);
    }

    private void applyStyles(Scene scene) {
        // Look up stylesheet from resources folder or classpath
        File cssFile = new File("resources/css/styles.css");
        if (cssFile.exists()) {
            scene.getStylesheets().add(cssFile.toURI().toString());
        } else {
            var resource = getClass().getResource("/css/styles.css");
            if (resource != null) {
                scene.getStylesheets().add(resource.toExternalForm());
            }
        }
    }

    public void showLandingView() {
        LandingView landingView = new LandingView(this);
        setRoot(landingView.getView());
    }

    public void showLoginView() {
        LoginView loginView = new LoginView(this, authService);
        setRoot(loginView.getView());
    }

    public void showRegisterView() {
        RegisterView registerView = new RegisterView(this, authService);
        setRoot(registerView.getView());
    }

    public void showCustomerDashboard(Customer customer) {
        CustomerDashboardView customerView = new CustomerDashboardView(this, customer);
        setRoot(customerView.getView());
    }

    public void showAdminDashboard(Admin admin) {
        AdminDashboardView adminView = new AdminDashboardView(this, admin);
        setRoot(adminView.getView());
    }

    public void handleUserNavigation(User user) {
        if (user instanceof Customer customer) {
            showCustomerDashboard(customer);
        } else if (user instanceof Admin admin) {
            showAdminDashboard(admin);
        } else {
            showLoginView();
        }
    }

    // Getters for services
    public UserRepository getUserRepository() { return userRepository; }
    public CategoryRepository getCategoryRepository() { return categoryRepository; }
    public AuthenticationService getAuthService() { return authService; }
    public ProductService getProductService() { return productService; }
    public InventoryService getInventoryService() { return inventoryService; }
    public CartService getCartService() { return cartService; }
    public DiscountService getDiscountService() { return discountService; }
    public PaymentService getPaymentService() { return paymentService; }
    public OrderService getOrderService() { return orderService; }
    public CustomerService getCustomerService() { return customerService; }
    public AdminService getAdminService() { return adminService; }
}
