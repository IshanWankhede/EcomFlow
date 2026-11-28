# 🛒 EcomFlow

### Smart E-Commerce Management System

**A Java OOP Course Project — demonstrating core Object-Oriented Programming principles through a modular, JavaFX e-commerce simulation with a custom CSS-styled UI.**

![Java](https://img.shields.io/badge/Java-17%2B-orange?logo=openjdk)
![Type](https://img.shields.io/badge/Type-Academic%20Project-blue)
![Interface](https://img.shields.io/badge/Interface-JavaFX%20%2B%20CSS-lightgrey)
![Status](https://img.shields.io/badge/Status-In%20Development-yellow)
![License](https://img.shields.io/badge/License-MIT-green)

> 📌 **Core Purpose:** *To demonstrate how Object-Oriented Programming concepts in Java can be applied to design and implement a modular, real-world e-commerce management system.*
>
> EcomFlow is **not primarily an e-commerce product** — it is an academic vehicle for learning and showcasing Java OOP design. Every class, relationship, and workflow in this project exists to illustrate a specific OOP concept in a realistic context.

---

## 📖 About the Project

EcomFlow is a **JavaFX desktop application** that simulates the core operations of an online shopping platform. It allows **customers** to browse products, manage a shopping cart, and place orders, while **admins** manage products, inventory, categories, and order fulfillment.

The system is intentionally built using **layered architecture** and **classic OOP design patterns** (abstraction, inheritance hierarchies, interface-based polymorphism) so that each design decision maps back to a specific Java OOP concept — making it suitable for coursework, viva presentations, and portfolio demonstration.

---

## 🎯 Objectives

- Apply core Java OOP concepts to a realistic, multi-module domain problem.
- Design a clean, layered architecture separating **models**, **services**, **repositories**, and **UI**.
- Demonstrate **abstraction** and **polymorphism** through product and payment hierarchies.
- Practice **encapsulation** and **defensive validation** across all entity classes.
- Build a **JavaFX desktop application** backed by PostgreSQL through plain JDBC, without Maven/Gradle or an ORM framework.

---

## ✨ Features

> The JavaFX application persists users, catalog data, orders, payments, inventory, and each customer's cart in PostgreSQL. Cart objects remain in memory as the active working copy and are synchronized through JDBC repositories.

### Customer Features
- Register and log in
- Browse all products
- Search products by name/keyword
- Filter products by category
- View detailed product information
- Add / remove items from cart, update quantities
- Keep cart items across sign-out and application restarts
- View cart with live subtotal and total
- Apply a discount/coupon at checkout
- Choose Razorpay online payment (UPI, cards, and netbanking) or Cash on Delivery
- Use a saved shipping address or enter a different one; optionally save it to the profile
- View an invoice containing the shipping address captured for that order
- Place an order and receive a generated invoice
- View order history and track order status
- Log out

Razorpay uses Payment Links in **test mode**. The app verifies the link status and paid amount before placing an online order. If Razorpay keys are absent or link creation fails, checkout uses the simulated demo UPI strategy instead.

### Admin Features
- Log in
- Add and delete products in the GUI (product updates are supported by the service/repository API; an admin GUI edit action is not currently exposed)
- View and search all products
- Assign products to the seeded categories
- Update inventory stock levels
- View all customer orders
- Update order status (e.g., PLACED → SHIPPED → DELIVERED)
- View registered customers
- **Delete a customer's account** (with confirmation prompt; the customer's past order history is retained for records, only the account itself is removed)
- Log out

---

## 👥 User Roles

| Role | Description |
|------|-------------|
| **Customer** | End user who browses products, manages a cart, and places orders. |
| **Admin** | Manages the product catalog, inventory, categories, and order lifecycle. |

Both roles inherit from a common **`User`** base class, sharing authentication and profile behavior while overriding role-specific operations — a direct demonstration of **inheritance** and **method overriding**.

---

## 🏗️ System Architecture

EcomFlow follows a **layered, package-based architecture** that separates concerns between data models, business logic, and the JavaFX GUI.

```mermaid
flowchart TD
    UI["gui package<br/>MainApp / CustomerDashboardView / AdminDashboardView"] --> SVC["service package<br/>Business Logic Layer"]
    SVC --> MODEL["model package<br/>Entity Classes"]
    SVC --> RI["repository interfaces"]
    RI --> JDBC["Jdbc*Repository"]
    RI --> MEM["In-memory user / product / category / order repositories"]
    JDBC --> DB[("PostgreSQL")]
    SVC --> IFACE["interfaces package<br/>Payment / Discountable"]
    IFACE --> PAY["payment package<br/>UPIPayment / CardPayment / COD / Razorpay"]
    IFACE --> DISC["discount package<br/>PercentageDiscount / FlatDiscount / NoDiscount"]
    MODEL --> ENUMS["enums package<br/>OrderStatus / PaymentStatus"]
```

**Layer responsibilities:**

| Layer | Responsibility |
|-------|-----------------|
| `gui` | JavaFX views/controllers and user interaction (calls services only, no business logic) |
| `service` | Business logic — validation, orchestration, workflows |
| `model` | Core entity classes (data + entity-level behavior) |
| `repository` | Repository interfaces and JDBC implementations; in-memory user, product, category, and order implementations are also retained |
| `interfaces` | Contracts implemented by payment and discount strategies |
| `payment` / `discount` | Concrete strategy implementations |
| `enums` | Fixed sets of constants (order status, payment status) |

### Repository pattern

Services depend on repository interfaces—including `UserRepository`, `ProductRepository`, `CategoryRepository`, `OrderRepository`, `PaymentRepository`, and `CartRepository`—rather than on JDBC classes. `MainApp` wires JDBC implementations for normal application use. The Repository pattern keeps persistence details behind an interface; JDBC-generated database IDs are assigned by repositories.

`CartService` keeps the customer's `Cart` as a working copy and persists every add, update, removal, and clear operation through `CartRepository`. On customer load, it resolves saved product IDs through `ProductRepository`, removes missing or out-of-stock products, clamps quantities to available stock, and reports adjustments once. Cart rows are isolated by user and cascade-delete with their customer or product.

Checkout stores a shipping-address snapshot with each order, independent of later profile edits. Saving a new address to the profile is opt-in. Razorpay checkout reserves stock and writes its pending order/payment atomically, releases the database connection before calling Razorpay, and only places the order after verifying the paid status and amount. Cancellation restores stock transactionally; a cancelled or failed attempt leaves the cart intact. Startup performs best-effort cleanup of stale pending Razorpay attempts.

All displayed prices and invoices use Indian rupees (₹). Orders created before shipping-address snapshots were added may have no saved address; their invoices show that the address is unavailable rather than substituting the customer's current profile address.

### High-Level Class Relationships

```mermaid
classDiagram
    class User {
        <<abstract>>
        -int userId
        -String name
        -String email
        -String password
        -String phone
        +login()
        +logout()
        +displayProfile()
    }

    class Customer {
        -Address address
        -Cart cart
        -List~Order~ orderHistory
        +browseProducts()
        +addToCart()
        +removeFromCart()
        +checkout()
        +viewOrders()
    }

    class Admin {
        +addProduct()
        +updateProduct()
        +deleteProduct()
        +manageInventory()
        +updateOrderStatus()
        +viewCustomers()
    }

    class Product {
        <<abstract>>
        -int productId
        -String name
        -double price
        -int quantity
        -String description
        -Category category
        +displayDetails()
        +calculateDiscount()* double
        +updateStock()
    }

    class Electronics {
        -String brand
        -int warranty
    }
    class Clothing {
        -String size
        -String material
    }
    class Grocery {
        -Date expiryDate
    }

    class Cart {
        -int cartId
        -Customer customer
        -List~CartItem~ cartItems
        +addItem()
        +removeItem()
        +updateQuantity()
        +calculateTotal()
        +clearCart()
        +displayCart()
    }

    class CartItem {
        -Product product
        -int quantity
        -double subtotal
        +calculateSubtotal()
        +displayItem()
    }

    class Order {
        -int orderId
        -Customer customer
        -List~OrderItem~ orderItems
        -double totalAmount
        -Date orderDate
        -OrderStatus status
        -String paymentMethod
        -Address shippingAddress
        +placeOrder()
        +cancelOrder()
        +calculateTotal()
        +updateStatus()
        +displayOrder()
    }

    class OrderItem {
        -Product product
        -int quantity
        -double price
        +calculateSubtotal()
        +displayItem()
    }

    class Payment {
        <<interface>>
        +pay() PaymentResult
        +refund()
    }

    class UPIPayment
    class CardPayment
    class CashOnDelivery
    class RazorpayPayment
    class PaymentResult
    class PaymentRecord
    class RazorpayClient

    class Discountable {
        <<interface>>
        +calculateDiscount()
    }

    class PercentageDiscount
    class FlatDiscount
    class NoDiscount

    User <|-- Customer
    User <|-- Admin
    Product <|-- Electronics
    Product <|-- Clothing
    Product <|-- Grocery
    Customer "1" --> "1" Cart
    Cart "1" --> "*" CartItem
    CartItem --> Product
    Customer "1" --> "*" Order
    Order "1" --> "*" OrderItem
    OrderItem --> Product
    Payment <|.. UPIPayment
    Payment <|.. CardPayment
    Payment <|.. CashOnDelivery
    Payment <|.. RazorpayPayment
    RazorpayPayment --> RazorpayClient
    RazorpayPayment --> PaymentResult
    Order --> PaymentRecord
    Discountable <|.. PercentageDiscount
    Discountable <|.. FlatDiscount
    Discountable <|.. NoDiscount
```

---

## 📂 Project Structure

```
EcomFlow/
├── lib/
│   ├── javafx-sdk-21.0.12/            # JavaFX SDK
│   ├── postgresql-42.7.15.jar         # PostgreSQL JDBC driver
│   ├── gson-2.11.0.jar                # Razorpay JSON parsing
│   └── core-3.5.3.jar                 # ZXing QR encoder (core only; no javase/AWT)
│
├── sql/
│   └── schema.sql                    # Idempotent PostgreSQL tables and additive columns
├── resources/                        # Everything the GUI loads at runtime (not compiled)
│   ├── css/
│   │   └── styles.css                # Single stylesheet for the whole app (dark theme for Landing/Auth, light theme for Dashboards)
│   ├── fonts/                        # Bundled premium font (loaded via Font.loadFont at startup)
│   │   ├── Sora-Regular.ttf
│   │   └── Sora-Bold.ttf
│   └── images/
│       ├── logo.png
│       ├── screenshots/              # Generated by CaptureScreenshots.java — used in README's Screenshots section
│       ├── icons/                    # Small UI icons (cart, logout, search, edit, delete...)
│       │   ├── cart.png
│       │   ├── logout.png
│       │   └── search.png
│       └── products/                 # Product images shown in cards/tables (Unsplash URLs for the demo catalog)
│           ├── laptop.png
│           ├── smartphone.png
│           ├── tshirt.png
│           └── ...
│
├── src/
│   └── com/
│       └── ecomflow/
│           │
│           ├── Main.java                     # Application entry point — launches MainApp
│           ├── CaptureScreenshots.java       # Dev utility: renders every screen and saves PNGs (requires javafx.swing — see its own header comment for the separate compile command)
│           │
│           ├── model/                        # Core entity classes
│           │   ├── User.java
│           │   ├── Customer.java
│           │   ├── Admin.java
│           │   ├── Product.java
│           │   ├── Electronics.java
│           │   ├── Clothing.java
│           │   ├── Grocery.java
│           │   ├── Category.java
│           │   ├── Cart.java
│           │   ├── CartItem.java
│           │   ├── PaymentRecord.java
│           │   ├── Order.java
│           │   ├── OrderItem.java
│           │   ├── Address.java
│           │   └── Invoice.java
│           │
│           ├── interfaces/                   # Contracts / abstractions
│           │   ├── Payment.java
│           │   └── Discountable.java
│           │
│           ├── payment/                      # Payment strategies and Razorpay test tools
│           │   ├── UPIPayment.java
│           │   ├── CardPayment.java
│           │   ├── CashOnDelivery.java
│           │   ├── RazorpayClient.java        # Razorpay Payment Links API client
│           │   ├── RazorpayPayment.java
│           │   ├── PaymentResult.java
│           │   ├── PendingPayment.java
│           │   ├── RazorpaySmokeTest.java
│           │   └── RazorpayFlowTest.java
│           │
│           ├── discount/                     # Discount strategy implementations
│           │   ├── PercentageDiscount.java
│           │   ├── FlatDiscount.java
│           │   └── NoDiscount.java
│           │
│           ├── service/                      # Business logic layer
│           │   ├── AuthenticationService.java
│           │   ├── ProductService.java
│           │   ├── CustomerService.java
│           │   ├── AdminService.java
│           │   ├── CartService.java
│           │   ├── OrderService.java
│           │   ├── PaymentService.java
│           │   ├── InventoryService.java
│           │   └── DiscountService.java
│           │
│           ├── repository/                   # Repository interfaces and implementations
│           │   ├── *Repository.java           # Repository contracts
│           │   ├── Jdbc*Repository.java       # PostgreSQL/JDBC implementations
│           │   ├── InMemory*Repository.java   # In-memory user/product/category/order implementations
│           │   ├── DBConnection.java
│           │   └── DbInitializer.java
│           ├── security/
│           │   └── PasswordUtil.java          # Salted password hashing/verification
│           ├── exceptions/
│           │   ├── DataAccessException.java
│           │   └── PaymentGatewayException.java
│           │
│           ├── enums/                        # Fixed constant sets
│           │   ├── OrderStatus.java
│           │   └── PaymentStatus.java
│           │
│           └── gui/                          # JavaFX GUI layer
│               ├── MainApp.java              # extends javafx.application.Application; owns the Stage, loads fonts/stylesheet, animated screen-swap
│               ├── LandingView.java          # dark animated hero/landing screen — the app's first screen
│               ├── AnimatedGradientBackground.java  # reusable animated gradient + radiating-ring effect, shared by LandingView and the Auth screens
│               ├── LoginView.java            # dark split-panel layout
│               ├── RegisterView.java         # dark split-panel layout
│               ├── CustomerDashboardView.java  # light theme
│               ├── AdminDashboardView.java   # light theme
│               ├── RazorpayCheckoutDialog.java # QR payment link, polling, countdown and cancellation
│               ├── ProductCard.java          # reusable image + details card component, with hover scale/shadow animation
│               └── GuiUtils.java             # shared alert/dialog/image-loading helpers
│
└── out/                               # Compiled .class files (generated, not committed)
```

**Why `resources/` sits outside `src/`:** CSS and image files aren't Java source, so they don't belong in the package tree — they're loaded at runtime as classpath resources (see Installation & Setup for the exact command).

📄 See [`ARCHITECTURE.md`](./ARCHITECTURE.md) for detailed module descriptions, package responsibilities, and additional sequence diagrams.

---

## 🧠 OOP Concepts Demonstrated

EcomFlow is built specifically to give every major Java OOP concept a concrete, working home in the codebase.

### 🔒 Encapsulation
All entity fields are declared `private`, exposed only through public getters/setters — protecting internal state from uncontrolled external access.

```java
public class Product {
    private double price;

    public double getPrice() { return price; }
    public void setPrice(double price) {
        if (price > 0) this.price = price;
    }
}
```

### 🧬 Inheritance
Two clear inheritance hierarchies drive the domain model:

```
User → Customer, Admin
Product → Electronics, Clothing, Grocery
```

`Customer` and `Admin` inherit shared identity/authentication behavior from `User`; `Electronics`, `Clothing`, and `Grocery` inherit shared pricing/stock behavior from `Product`.

### 🔁 Polymorphism

**Compile-time (Method Overloading):** multiple constructors/methods with different parameter lists (e.g., overloaded `Product` constructors for different subclass needs).

**Runtime (Method Overriding):** subclasses override abstract/parent behavior, and callers interact through the parent type.

```java
Payment payment = new UPIPayment();
payment.pay();   // resolved at runtime based on actual object type
```

### 🎭 Abstraction
`Product` is declared `abstract` with at least one abstract method, forcing every subclass to define its own discount logic:

```java
abstract class Product {
    abstract double calculateDiscount();
}
```

### 🔌 Interfaces
- **`Payment`** — implemented by `UPIPayment`, `CardPayment`, `CashOnDelivery`
- **`Discountable`** — implemented by `PercentageDiscount`, `FlatDiscount`, `NoDiscount`

Interfaces decouple *what* an operation does from *how* each strategy performs it.

### 🏗️ Constructors & Constructor Overloading
Entity classes provide both default and parameterized constructors, with overloading used where a class needs to be built from different sets of initial data.

### 🔑 `this` Keyword
Used consistently to disambiguate instance fields from constructor/method parameters:

```java
public Customer(String name, String email) {
    this.name = name;
    this.email = email;
}
```

### ⬆️ `super` Keyword
Used in subclasses to invoke parent constructors and reuse shared parent logic:

```java
public Customer(String name, String email, String password, String phone, Address address) {
    super(name, email, password, phone);
    this.address = address;
}
```

### 📌 Static Members
Shared, class-level data is modeled with static fields/methods:

```java
private static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/ecomflow";
```

Database-generated identity values are used for persisted users, products, categories, and orders; static constants hold fixed configuration such as the default JDBC URL.

### 🔓 Access Modifiers
| Modifier | Usage in EcomFlow |
|----------|--------------------|
| `private` | Entity fields (encapsulation) |
| `public` | Getters/setters, service methods, class declarations |
| `protected` | Fields/methods intended for subclass access (e.g., shared `User` internals) |
| *default (package-private)* | Internal helper classes/methods used only within the same package |

### ⬆️⬇️ Upcasting & Downcasting
Payment and discount strategies are referenced via their interface type (**upcasting**) and, where strategy-specific behavior is needed, cast back to the concrete type (**downcasting**):

```java
Payment payment = new CardPayment();     // Upcasting
if (payment instanceof CardPayment cp) { // Downcasting (pattern variable)
    cp.showCardSpecificDetails();
}
```

---

## 🔄 Application Workflow

### Main Flow

```mermaid
flowchart TD
    A[Launch App] --> B[Login / Register Screen]
    B --> C{Action}
    C -->|Login| D[AuthenticationService]
    C -->|Register| E[Create New User]
    C -->|Exit| F[Close Application]
    D --> G{Identify Role}
    G -->|Customer| H[Customer Dashboard]
    G -->|Admin| I[Admin Dashboard]
```

### Customer Flow

```mermaid
flowchart TD
    A[Customer Dashboard] --> B[View Products]
    B --> C[Search / Filter]
    C --> D[View Product Details]
    D --> E[Add to Cart]
    E --> F[View Cart]
    F --> G[Checkout]
    G --> H[Apply Discount]
    H --> I[Choose Saved or New Address]
    I --> J{Payment Method}
    J -->|Razorpay| K[Reserve Stock and Create Pending Order]
    K --> L[Create Payment Link and Show QR]
    L --> M[Verify Paid Status and Amount]
    M -->|Paid| N[Place Order and Clear Cart]
    J -->|Cash on Delivery| O[Place COD Order]
    O --> P[Update Inventory and Clear Cart]
    N --> Q[Generate Invoice]
    P --> Q
```

### Admin Flow

```mermaid
flowchart TD
    A[Admin Dashboard] --> B[Manage Products]
    B --> C[Add / Delete Product]
    A --> D[Manage Inventory]
    A --> E[View Orders]
    E --> F[Update Order Status]
```

---

## 🛠️ Technology Stack

| Category | Technology |
|-----------|-------------|
| Language | Java |
| Version | Java 17+ (recommended) |
| Paradigm | Object-Oriented Programming |
| Data Storage | PostgreSQL via plain JDBC; carts and payments are persisted |
| Interface | JavaFX GUI, styled with custom CSS |
| Styling | JavaFX CSS (`resources/css/styles.css`) |
| Build | Manual compilation via `javac`/`java` with the JavaFX SDK on the module path (no Maven/Gradle required) |
| External Libraries | JavaFX SDK, PostgreSQL JDBC driver, Gson, ZXing Core (QR generation); no ORM or build framework |
| Online Payments | Razorpay Payment Links API using Java `HttpClient` (test mode only) |

---

## 📦 Java Concepts Used

- Classes & Objects
- Encapsulation
- Inheritance (single-level, multi-class hierarchies)
- Polymorphism (compile-time & runtime)
- Abstraction (abstract classes & methods)
- Interfaces (multiple interface implementation)
- Constructors & Constructor Overloading
- Method Overloading & Method Overriding
- Static Variables, Methods, and Blocks
- Access Modifiers (`public`, `private`, `protected`, default)
- `this` and `super` keywords
- Upcasting & Downcasting
- Exception Handling (`try` / `catch` / `finally` / `throw` / `throws`, custom exceptions)
- Java Collections Framework (`ArrayList`, `HashMap`, `HashSet`) for the active in-memory cart working copy, strategy registries, and retained in-memory repositories
- Enums (`OrderStatus`, `PaymentStatus`)

---

## 🎨 JavaFX UI Design

`MainApp` (extends `javafx.application.Application`) owns a single `Stage` and swaps its root `Node` between screens via a shared `switchSceneWithFade(Node newRoot)` helper — the JavaFX equivalent of `CardLayout`, except every transition fades the old screen out and the new one in rather than cutting instantly. Each screen uses whatever layout (`BorderPane`, `GridPane`, `FlowPane`, `HBox`/`VBox`) fits it best, and every screen loads the same `styles.css` stylesheet so the app shares one consistent visual language.

EcomFlow intentionally runs **two coordinated themes**: a dark, premium theme for the Landing page and Login/Register (where first impressions matter most), and a light, clean "shop" theme for the actual Customer/Admin dashboards (where scanability and long reading sessions matter more). Both share the same accent color and typography so they still read as one product, not two different apps bolted together.

### Visual Design System (`resources/css/styles.css`)

| Token | Value | Used for |
|-------|-------|----------|
| `--bg-dark` | `#0B0B0F` | Landing page and Login/Register backgrounds |
| `--gradient-hero` | `linear-gradient(135deg, #1a0533, #6B21E8, #0B0B0F)` | Animated gradient on Landing's hero and the Auth screens' side panel |
| `--accent` | `#FF6B35` | Primary CTAs, highlights — used consistently on both the dark and light theme |
| `--accent-dark` | `#E8551F` | Accent hover/pressed state |
| `--surface-dark` | `#15151C` | Cards and the form panel on dark screens |
| `--text-light` | `#F5F5F7` | Primary text on dark backgrounds |
| `--text-light-muted` | `#9CA3AF` | Secondary text on dark backgrounds |
| `--bg-light` | `#FFFFFF` / `#FAFAFA` | Customer/Admin Dashboard backgrounds |
| `--text-dark` | `#111111` | Primary text on light backgrounds |
| `--text-dark-muted` | `#6B7280` | Secondary text on light backgrounds |
| `--cta-black` | `#111111` | Primary "Add to Cart"/"Buy" buttons on the dashboards (reserving `--accent` orange for secondary highlights and status chips) |
| `--radius-card` | `12px` | Cards, buttons, and input fields across both themes |
| Font | **Sora** (bundled `.ttf`, see below) | Headings and body text across the whole app |

> JavaFX CSS doesn't support real CSS custom properties (`var()`) — the table above documents the palette by name; in `styles.css` each hex value is hardcoded wherever it's used.

**Bundled font:** Sora is shipped as `.ttf` files under `resources/fonts/` and loaded explicitly at startup in `MainApp.init()` via `Font.loadFont(...)` for each weight used, rather than relying on it being installed on the user's machine — this is required, since JavaFX (unlike a browser) won't fall back to downloading a web font.

**Design principles applied:**
- Dark theme: an animated gradient background (not static — see Animation below), generous negative space, left-aligned asymmetric hero layout rather than centered text
- Light theme: generous white space and card-based layout instead of dense forms/tables
- Soft drop shadows (`-fx-effect: dropshadow(...)`) on cards and dialogs for depth, deepening further on hover
- Rounded corners (`-fx-background-radius`) on buttons, cards, and input fields across both themes
- Hover and pressed states on every clickable element, combining CSS pseudo-classes with Java-driven scale transitions (see Animation below)
- Product images given equal, fixed-size treatment (`ImageView` with `setPreserveRatio(true)` and a clipped fixed frame) so the catalog grid stays visually even regardless of source image dimensions

### Animation

JavaFX CSS has no `@keyframes` equivalent, so every true animation in the app is built in Java using `javafx.animation` classes rather than CSS alone — CSS handles static styling, Java code handles motion:

| Effect | Where | Built with |
|--------|-------|-----------|
| Breathing gradient background | Landing page hero, Login/Register side panel | `AnimatedGradientBackground.java` — a looping `Timeline` interpolating `-fx-background-color` gradient stops |
| Radiating ring / "radar ping" | Landing page hero visual | Multiple `Circle` nodes, each on an independent, staggered, looping `ScaleTransition` + `FadeTransition` combo |
| Hero content fade-in | Landing page, on load | `FadeTransition` (opacity 0 → 1) |
| Button hover | Every button, every screen | `ScaleTransition` (~1.03x) on mouse enter/exit, paired with a CSS color/shadow change |
| Screen-to-screen navigation | Every screen swap | `MainApp.switchSceneWithFade()` — short fade-out/fade-in wrapping the root swap |
| Product grid load | Customer Dashboard → Browse Products | Combined `FadeTransition` + `TranslateTransition` (subtle upward slide) on the grid container |
| Product card hover | Every `ProductCard` | `ScaleTransition` (~1.02x) + deepening CSS shadow |
| Invoice reveal | Checkout, after a successful order | Combined `FadeTransition` + scale-up (~0.95 → 1.0) |
| Cart total update | Cart screen, on quantity/removal change | Brief `ScaleTransition` "pulse" on the total label |

### Screens

**Landing Page** (`LandingView`, dark theme) — the app's first screen, shown before any authentication. Top nav bar with the EcomFlow wordmark and a small outlined "Sign In" button; an asymmetric two-column hero below it — left column holds an eyebrow badge, a bold left-aligned headline, a muted subheading, and the Sign In / Sign Up button pair (Sign Up filled `--accent`, Sign In outlined); right column holds the animated radiating-ring visual described above, over a faint scattered-dot background texture.

**Login / Register** (dark theme, split-panel) — a two-pane layout: the left pane reuses `AnimatedGradientBackground` with the EcomFlow wordmark, a short motivating line, and a simple numbered onboarding list; the right pane is a `--surface-dark` panel holding the actual form (email/password, or name/email/password/phone/address for Register), centered and capped around 380–420px wide, with a link at the bottom to switch between the two forms without returning to the Landing page. Both forms use generic `xyz` / `xyz@gmail.com`-style placeholder text — nothing that looks like a real person's data.

**Customer Dashboard** (light theme) — left-hand navigation rail (Browse, Cart, Orders, Profile) built with a `VBox`; main content area on the right:
- *Browse Products* — a responsive `FlowPane`/`GridPane` grid of `ProductCard` components (image, name, price, category badge, `--cta-black` "Add to Cart" button), with a search field and category filter above the grid, spanning a wide multi-category demo catalog (Electronics, Clothing, Grocery, and more — see Sample Product Catalog below)
- *Cart* — list of items with thumbnail, quantity control, remove button, and a live-updating, pulse-animated total
- *Checkout* — coupon field, address form, payment method selector, and an animated invoice reveal on success
- *Order History* — a styled table/list with a colored status chip per row (color varies by `OrderStatus`)
- *Profile* — read/edit account details in a card layout

**Admin Dashboard** (light theme, same shell pattern) — Products (add/update/delete, table with thumbnails), Inventory (stock +/− controls), Orders (status-update dropdown per row), and Customers (read-only list **plus a Delete button per row**, which shows a confirmation `Alert` before removing the account — their past orders are kept, only the account itself is removed).

**Admin Dashboard** — same navigation-rail shell, different sections:
- *Products* — add/update/delete forms in a dialog or side panel, backed by a `TableView` with thumbnail, name, price, and stock columns
- *Inventory* — quick stock adjustment controls per product
- *Orders* — `TableView` with a status dropdown (`ComboBox<OrderStatus>`) per row, enforcing the same lifecycle rules as the service layer
- *Customers* — read-only `TableView` of registered customers

---

## 🚀 Installation & Setup

### Why an extra step vs. plain Java
Up to Java 8, JavaFX shipped bundled inside the JDK. **From Java 11 onward, JavaFX is a separate SDK** that Oracle/Gluon distribute independently — this is a normal, well-documented requirement for any JavaFX project on a modern JDK, not something specific to EcomFlow. You only need to download and point to it once.

### Prerequisites
- Java Development Kit (JDK) **17 or higher**, installed and available on your `PATH`
- The **JavaFX SDK** (a separate download — see below)
- A running **PostgreSQL** server
- Git (to clone the repository)

### 1. Clone the repository
```bash
git clone https://github.com/<your-username>/ecomflow.git
cd ecomflow
```

### 2. Download the JavaFX SDK
1. Go to [gluonhq.com/products/javafx](https://gluonhq.com/products/javafx/) and download the **SDK** (not "jmods") for your OS, matching your JDK version (JavaFX 21 pairs well with JDK 17+).
2. Unzip it and place the folder inside the project as `lib/javafx-sdk-21.0.12/` (matching the Project Structure above), or adjust the command paths to match your SDK version.

### 3. Verify Java is installed
```bash
java -version
javac -version
```

### 4. Database Setup

Create the database once (the application creates its tables from `sql/schema.sql` at startup):

```bash
psql -U postgres -c "CREATE DATABASE ecomflow;"
```

Set the connection settings and the initial demo-admin password in the same terminal session used to launch EcomFlow. `ADMIN_PASSWORD` is only required when the demo admin account is first seeded; setting it later does not reset an existing account.

**Windows PowerShell**

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/ecomflow"
$env:DB_USER = "postgres"
$env:DB_PASS = "your-postgres-password"
$env:ADMIN_PASSWORD = "choose-a-strong-admin-password"
```

**Linux / macOS**

```bash
export DB_URL="jdbc:postgresql://localhost:5432/ecomflow"
export DB_USER="postgres"
export DB_PASS="your-postgres-password"
export ADMIN_PASSWORD="choose-a-strong-admin-password"
```

### 5. Compile the project

JavaFX classes live on the **module path**, not the regular classpath, so both `javac` and `java` need a `--module-path` pointing at the JavaFX SDK's `lib` folder, plus `--add-modules` naming the JavaFX modules used.

**Windows PowerShell**

```powershell
$sources = Get-ChildItem -Path src -Recurse -Filter *.java | ForEach-Object { $_.FullName }
New-Item -ItemType Directory -Force -Path out | Out-Null
javac --module-path "lib\javafx-sdk-21.0.12\lib" --add-modules javafx.controls,javafx.fxml,javafx.swing -cp "lib\*" -d out $sources
```

**Linux / macOS**

```bash
mkdir -p out
find src -type f -name '*.java' -print0 | xargs -0 javac --module-path lib/javafx-sdk-21.0.12/lib --add-modules javafx.controls,javafx.fxml,javafx.swing -cp 'lib/*' -d out
```

### 6. Run the application

Run from the project root so `sql/schema.sql` and the `resources/` directory can be found.

**Windows PowerShell**

```powershell
java --module-path "lib\javafx-sdk-21.0.12\lib" --add-modules javafx.controls,javafx.fxml,javafx.swing -cp "out;resources;lib\*" com.ecomflow.Main
```

**Linux / macOS**

```bash
java --module-path lib/javafx-sdk-21.0.12/lib --add-modules javafx.controls,javafx.fxml,javafx.swing -cp 'out:resources:lib/*' com.ecomflow.Main
```

### IDE setup (recommended over raw terminal commands)

Typing the module-path flags by hand every time gets old fast — most people configure their IDE once instead:

**IntelliJ IDEA**
1. `File → Project Structure → Libraries → +` and add the JavaFX SDK's `lib` folder as a library.
2. `Run → Edit Configurations` on your `Main` run configuration, add to **VM options**:
   `--module-path "lib/javafx-sdk-21.0.12/lib" --add-modules javafx.controls,javafx.fxml,javafx.swing`
3. Mark the `resources` folder as a **Resources Root** (right-click → Mark Directory as) so it's automatically on the runtime classpath.

**Eclipse**
1. Install the **e(fx)clipse** plugin from the Eclipse Marketplace (adds JavaFX project support and a UI builder).
2. Right-click project → `Build Path → Configure Build Path → Libraries → Add External JARs`, add all `.jar` files from the JavaFX SDK's `lib` folder.
3. In the Run Configuration's **Arguments → VM arguments**, add the same `--module-path`/`--add-modules` flags as above.

**VS Code**
1. Install the **Extension Pack for Java** and the **JavaFX Support** extension.
2. Ensure `.vscode/settings.json` includes `"java.project.referencedLibraries": ["lib/**/*.jar"]`; this makes the PostgreSQL, Gson, and ZXing Core jars available to VS Code.
3. Configure the `Main` launch entry with JavaFX `vmArgs` and an `env` object as shown below. Keep real credentials local and never commit them.

```json
{
  "mainClass": "com.ecomflow.Main",
  "vmArgs": "--module-path lib/javafx-sdk-21.0.12/lib --add-modules javafx.controls,javafx.fxml,javafx.swing",
  "env": {
    "DB_URL": "jdbc:postgresql://localhost:5432/ecomflow",
    "DB_USER": "postgres",
    "DB_PASS": "<your-local-database-password>",
    "ADMIN_PASSWORD": "<choose-an-initial-admin-password>",
    "RAZORPAY_KEY_ID": "rzp_test_<your-test-key-id>",
    "RAZORPAY_KEY_SECRET": "<your-test-key-secret>"
  }
}
```

`DB_URL` and `DB_USER` default to the local EcomFlow database and `postgres`; `DB_PASS` defaults to an empty password. `ADMIN_PASSWORD` is only used when the seeded admin is first created. Razorpay keys are optional; without them online checkout falls back to demo UPI.

### Razorpay Test Mode Setup

EcomFlow integrates Razorpay's **Payment Links API in test mode only**. It creates a standard payment link (not a Razorpay order, checkout.js flow, UPI deep link, or QR Codes API request). The modal renders the short URL as a QR code with ZXing Core and JavaFX; it also provides an external payment-page button and copy-link action.

1. Create or use a Razorpay account with **test mode** enabled and obtain its test Key ID and Key Secret.
2. Set `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET` in the local VS Code launch configuration's `env` object or in the environment used to launch the app. Do not put keys in Java source, screenshots, commits, or shared configuration.
3. Start EcomFlow and choose **Pay online - Razorpay (UPI / Cards / Netbanking)** at checkout. The dialog checks status every four seconds on a background thread. An order is placed only after the API reports `paid` and the paid paise amount matches the order total.

The Razorpay link expiry is 20 minutes because Razorpay requires at least 15 minutes. The in-app countdown is five minutes; when it expires, the customer cancels, or the dialog closes, the app requests link cancellation and releases reserved stock if cancellation is confirmed. A stale-payment cleanup also runs at startup for pending attempts older than 25 minutes. A payment reported after an order has already been cancelled is not marked as a placed order and is logged as requiring refund review.

If either Razorpay environment variable is missing or link creation fails, checkout displays a notice and completes through the simulated demo UPI strategy using `demo@ecomflow`. A temporary polling/network failure is treated as pending and does not trigger the demo fallback. Cash on Delivery is also available.

**Smoke test (creates, fetches, and cancels a ₹10 test link):**

```powershell
# Set these in the current terminal session; replace placeholders with test credentials.
$env:RAZORPAY_KEY_ID = "rzp_test_<your-test-key-id>"
$env:RAZORPAY_KEY_SECRET = "<your-test-key-secret>"

java -cp "out;resources;lib\*" com.ecomflow.payment.RazorpaySmokeTest
```

**End-to-end flow test:** `RazorpayFlowTest` creates a uniquely named test customer, places one in-stock product in their cart, opens a payment link, polls for up to three minutes, then cancels if still pending. It does not automatically delete the test customer/order records. It requires the database environment variables, a database initialized with the EcomFlow schema, at least one product with stock, and Razorpay test credentials. Run only against a disposable database where creating test records is acceptable.

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/ecomflow"
$env:DB_USER = "postgres"
$env:DB_PASS = "<your-local-database-password>"
$env:RAZORPAY_KEY_ID = "rzp_test_<your-test-key-id>"
$env:RAZORPAY_KEY_SECRET = "<your-test-key-secret>"

java -cp "out;resources;lib\*" com.ecomflow.payment.RazorpayFlowTest
```

Environment variables configured only in `.vscode/launch.json` are available to that VS Code launch, not to a separate PowerShell terminal. Use a Java launch configuration with the test class as `mainClass` to run a smoke/flow test from VS Code.

---

## ▶️ How to Use

### As a Customer
1. On launch, you land on the **Landing Page** — click **Sign Up** to register a new account (there's no pre-seeded demo customer), or **Sign In** if you already have one.
2. From the Customer Dashboard, browse or search products across the full catalog.
3. Add desired products to your cart and adjust quantities.
4. Proceed to **Checkout**, apply a discount code if available, choose the saved address or enter a different one, and optionally save it to your profile.
5. Choose Razorpay for a test-mode online payment or Cash on Delivery. The online option is selected by default; if Razorpay is unavailable, the demo UPI fallback is used.
6. Confirm the order to receive a generated invoice with the address snapshot for that order.
7. Visit **Order History** at any time to view past orders and track status.

### As an Admin
1. From the Landing Page, click **Sign In** and log in with the demo admin credentials above.
2. Use **Add / Delete Product** to manage the catalog. An edit action is not currently exposed in the GUI; `ProductService.updateProduct` is available at the service layer.
3. Use **Manage Inventory** to adjust stock levels.
4. Use **View Orders** and **Update Order Status** to progress orders through their lifecycle (`PLACED → CONFIRMED → PACKED → SHIPPED → OUT_FOR_DELIVERY → DELIVERED`).
5. Use **Customers** to view registered customers, and **delete an account** if needed (a confirmation prompt appears first; that customer's past orders remain on record).
6. Coupon codes are built into the application and are applied by customers during checkout.

---

## 🧪 Sample Credentials

The first launch seeds an admin account only if `admin@ecomflow.com` does not already exist. Set `ADMIN_PASSWORD` before that first launch; the password is salted and hashed before it reaches the repository/database. EcomFlow does not ship a default plaintext admin password.

| Role | Email | Password |
|------|-------|----------|
| Admin | `admin@ecomflow.com` | Value supplied through `ADMIN_PASSWORD` when the account is first created |

There is **no pre-seeded demo Customer account** — register a new Customer from the Landing page's Sign Up flow to test the customer-facing features. (This is deliberate: it keeps the Admin's Customers list meaningfully empty on first run, so adding/deleting accounts is easy to demonstrate.)

### Sample Product Catalog

The demo catalog spans roughly 16–20 products across multiple categories, each with a real Unsplash product photo:

| Category | Sample Products |
|-----------|------------------|
| Electronics | Laptop, Smartphone, Headphones, Smartwatch, Camera, Wireless Earbuds |
| Clothing | T-Shirt, Jeans, Jacket, Sneakers, Hoodie, Sunglasses |
| Grocery | Rice, Milk, Coffee, Honey, Pasta, Olive Oil |

The authoritative, idempotent demo seed is in `MainApp.seedInitialData()`.

---

## 📸 Screenshots

Screenshots are generated with `src/com/ecomflow/CaptureScreenshots.java`, a standalone JavaFX utility that saves PNGs to `resources/images/screenshots/`. It connects to the configured PostgreSQL database and writes demo customer/order data; use a disposable database when running it. It requires the `javafx.swing` module.

After running it, embed the results here, e.g.:

<!-- ![Landing Page](resources/images/screenshots/landing_page.png) -->
<!-- ![Login Screen](resources/images/screenshots/login_screen.png) -->
<!-- ![Register Screen](resources/images/screenshots/register_screen.png) -->
<!-- ![Customer Browse](resources/images/screenshots/customer_browse.png) -->
<!-- ![Customer Cart](resources/images/screenshots/customer_cart.png) -->
<!-- ![Customer Checkout](resources/images/screenshots/customer_checkout.png) -->
<!-- ![Customer Orders](resources/images/screenshots/customer_orders.png) -->
<!-- ![Admin Products](resources/images/screenshots/admin_products.png) -->
<!-- ![Admin Orders](resources/images/screenshots/admin_orders.png) -->
<!-- ![Admin Customers](resources/images/screenshots/admin_customers.png) -->

---

## 🧪 Manual Verification Checklist

Run these checks against a disposable PostgreSQL database. Record stock values and order IDs before each checkout/cancellation.

- [ ] Register a customer with valid details; verify the customer appears after navigating away and returning.
- [ ] Log in with the correct password; verify an incorrect password is rejected without exposing the password in an error or log.
- [ ] Browse the catalog; search by a partial product name; filter by category; clear each filter and confirm the complete catalog returns.
- [ ] Add multiple products to the cart; increase/decrease quantities; remove a product; verify the displayed subtotal updates and each change persists after sign-out/sign-in and app restart.
- [ ] Log in as a second customer and verify their cart is separate from the first customer's cart.
- [ ] Reduce a cart product's stock below its saved quantity, then log in: verify the quantity is clamped and a one-time notice appears. Set a saved product's stock to zero and verify the cart row is removed.
- [ ] In checkout, verify the two options are Razorpay (selected by default) and Cash on Delivery. Verify a saved address starts selected/read-only, a different address enables editing, and profile saving is opt-in.
- [ ] Complete a COD order and verify the order, payment record, stock change, and persisted cart clear.
- [ ] With Razorpay test credentials, use the test payment page to complete an online checkout; verify the QR/link, status polling, verified order, payment record, stock reservation, and cart clear.
- [ ] Cancel Razorpay checkout using the Cancel button, dialog X, and five-minute countdown. Verify the dialog closes, the link is cancelled, stock is restored once, and the persisted cart remains.
- [ ] Test missing Razorpay keys and payment-link creation failure; verify the demo-payment notice and simulated UPI completion. Simulate a polling/network error and verify the payment remains pending rather than failing over.
- [ ] Run `RazorpaySmokeTest` with test keys; confirm it prints a payment URL and create/fetch/cancel statuses. Run `RazorpayFlowTest` only against a disposable/test database.
- [ ] Apply each coupon on a separate checkout: `SAVE10` (10%), `SAVE20` (20%), `FLAT50` (₹50), and `FLAT100` (₹100). Verify the displayed discount and payable total; flat coupons must not make the payable total negative.
- [ ] Submit an invalid coupon and verify it is rejected; also test checkout without a coupon.
- [ ] Open order history and verify each placed order, its item snapshots, shipping-address snapshot, total, and status are present after navigating away or restarting. Edit the customer's profile address and confirm old invoices still show their original address.
- [ ] Record stock, place an order, cancel it, and verify stock is restored exactly once. Try cancelling it a second time and confirm stock is not restored again.
- [ ] Try to change a cancelled order back to another status; verify the action is blocked and its status remains `CANCELLED`.
- [ ] As admin, add a product and verify it appears in the catalog; delete it and verify it disappears.
- [ ] **Product edit:** the service/repository update API exists, but there is currently no product-edit action in the admin GUI. This GUI test is blocked until that action is added.
- [ ] Restock a product and verify its stock count updates in the inventory view and after reopening the view.
- [ ] Advance a non-cancelled order through valid statuses; verify the new status persists after reopening the orders view.
- [ ] Delete a customer who has orders. Verify the customer is removed but the order rows and item snapshots remain visible to the admin (with no live customer attached).
- [ ] Restart the application. Verify users, products, categories, orders, stock, and statuses persist and startup seeding creates no duplicates.

### Validation Rules

- Product price must be greater than 0.
- Product quantity cannot be negative.
- Email and password fields cannot be empty.
- Product name cannot be empty.
- Cannot add an unavailable product to the cart.
- Cannot order a quantity greater than available stock.
- Cannot checkout an empty cart.
- Cannot cancel a delivered order.
- Cannot apply an invalid discount code.
- Pincode must pass basic format validation.
- A Razorpay order is not marked placed until the payment link reports paid and its paid amount matches the order amount.
- Persisted cart quantities are positive and are reconciled with current product stock when the customer is loaded.

### Exception Handling

Custom exceptions are used to represent domain-specific failure cases, handled using `try` / `catch` / `finally` / `throw` / `throws`:

- `InvalidLoginException`
- `ProductNotFoundException`
- `InsufficientStockException`
- `EmptyCartException`
- `InvalidPaymentException`

---

## 🔮 Future Enhancements

Potential future directions:

- Schema migration tooling and automated PostgreSQL integration tests
- Admin GUI product editing
- REST API layer using Spring Boot
- Web frontend (e.g., React)
- JWT-based authentication
- Razorpay production-mode credentials and deployment configuration
- Email notifications
- Product recommendation system
- AI-powered shopping assistant / chatbot
- Cloud deployment
- Docker containerization
- Admin analytics dashboard

---

## 📚 Learning Outcomes

By completing EcomFlow, this project demonstrates practical understanding of:

- Core Java syntax and program structure
- Designing classes, objects, and their relationships
- Encapsulation for safe, controlled data access
- Inheritance for modeling shared behavior across related entities
- Polymorphism (compile-time and runtime) for flexible, extensible behavior
- Abstraction for defining contracts without dictating implementation
- Interfaces for decoupled, strategy-based design (payments, discounts)
- Constructors, `this`, and `super` for proper object initialization
- Access modifiers for controlling visibility and encapsulation boundaries
- Static members for shared, class-level state
- Exception handling for robust, predictable failure modes
- Java Collections (`ArrayList`, `HashMap`, `HashSet`) for the active cart working copy, strategy registries, and alternate user/product/category/order repository implementations
- Modular, layered software architecture

---

## 👨‍💻 OOP Concepts Summary

| Concept | Where It's Used |
|----------|------------------|
| Encapsulation | Private fields + getters/setters in every model class |
| Inheritance | `User → Customer, Admin` · `Product → Electronics, Clothing, Grocery` |
| Polymorphism | `Payment`/`Discountable` implementations, overridden `calculateDiscount()` |
| Abstraction | Abstract `Product` class with abstract `calculateDiscount()` |
| Interfaces | `Payment`, `Discountable` |
| Constructors | Default & parameterized constructors across all models |
| Constructor Overloading | `Product` and subclass constructors |
| Method Overloading | Service-layer utility methods with varying parameters |
| Method Overriding | `displayDetails()`, `calculateDiscount()`, `pay()`, role-specific `User` methods |
| Static Members | Fixed configuration constants; persisted entity IDs are assigned by PostgreSQL |
| Access Modifiers | `private`, `protected`, `public`, default — across models and services |
| `this` Keyword | Constructor parameter disambiguation |
| `super` Keyword | Subclass constructors calling parent (`User`, `Product`) constructors |
| Upcasting / Downcasting | `Payment payment = new UPIPayment();` and safe casts back to concrete types |

---

## 🤝 Contribution

This is an academic/portfolio project. Suggestions and improvements are welcome:

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/your-feature`)
3. Commit your changes
4. Open a pull request describing the change

---

## 📄 License

This project is released under the [MIT License](./LICENSE) — free to use for learning and portfolio purposes.

---

<p align="center">Built with ☕ Java and a focus on solid Object-Oriented Design.</p>
