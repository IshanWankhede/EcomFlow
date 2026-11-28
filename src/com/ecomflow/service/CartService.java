package com.ecomflow.service;

import java.sql.Connection;
import java.util.List;

import com.ecomflow.exceptions.EmptyCartException;
import com.ecomflow.model.Cart;
import com.ecomflow.model.CartItem;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Product;
import com.ecomflow.repository.CartRepository;
import com.ecomflow.repository.JdbcCartRepository;
import com.ecomflow.repository.JdbcProductRepository;
import com.ecomflow.repository.ProductRepository;

public class CartService {
    private final CartRepository cartRepository;
    private final ProductRepository productRepository;

    public CartService() {
        this(new JdbcCartRepository(), new JdbcProductRepository());
    }

    public CartService(CartRepository cartRepository, ProductRepository productRepository) {
        if (cartRepository == null || productRepository == null) {
            throw new IllegalArgumentException("Cart and product repositories cannot be null.");
        }
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
    }

    public void loadCart(Customer customer) {
        if (customer == null || customer.getUserId() <= 0) {
            throw new IllegalArgumentException("A persisted customer is required to load a cart.");
        }
        Cart loadedCart = new Cart(customer);
        boolean adjusted = false;
        List<CartRepository.ItemQuantity> storedItems = cartRepository.loadItems(customer.getUserId());
        for (CartRepository.ItemQuantity storedItem : storedItems) {
            Product product = productRepository.getProductById(storedItem.productId());
            if (product == null || product.getStock() <= 0) {
                cartRepository.removeItem(customer.getUserId(), storedItem.productId());
                adjusted = true;
                continue;
            }
            int quantity = Math.min(storedItem.quantity(), product.getStock());
            if (quantity != storedItem.quantity()) {
                cartRepository.saveItem(customer.getUserId(), storedItem.productId(), quantity);
                adjusted = true;
            }
            loadedCart.addItem(product, quantity);
        }
        if (adjusted) {
            loadedCart.markItemsAdjustedOnLoad();
        }
        customer.setCart(loadedCart);
    }

    public void addItem(Cart cart, Product product, int quantity) {
        if (cart == null) {
            throw new IllegalArgumentException("Cart cannot be null.");
        }
        if (product == null) {
            throw new IllegalArgumentException("Product cannot be null.");
        }
        if (product.getStock() <= 0) {
            throw new IllegalArgumentException("Cannot add '" + product.getName() + "' to cart: product is out of stock.");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than 0.");
        }
        int mergedQuantity = quantity;
        for (CartItem item : cart.getItems()) {
            if (item.getProduct().getProductId() == product.getProductId()) {
                mergedQuantity += item.getQuantity();
                break;
            }
        }
        int userId = persistentOwnerId(cart);
        if (userId > 0) {
            cartRepository.saveItem(userId, product.getProductId(), mergedQuantity);
        }
        cart.addItem(product, quantity);
    }

    public boolean removeItem(Cart cart, int productId) {
        if (cart == null) {
            throw new IllegalArgumentException("Cart cannot be null.");
        }
        int userId = persistentOwnerId(cart);
        if (userId > 0) {
            cartRepository.removeItem(userId, productId);
        }
        return cart.removeItem(productId);
    }

    public void updateQuantity(Cart cart, int productId, int newQuantity) {
        if (cart == null) {
            throw new IllegalArgumentException("Cart cannot be null.");
        }
        boolean containsItem = cart.getItems().stream()
                .anyMatch(item -> item.getProduct().getProductId() == productId);
        int userId = persistentOwnerId(cart);
        if (userId > 0 && containsItem) {
            if (newQuantity <= 0) {
                cartRepository.removeItem(userId, productId);
            } else {
                cartRepository.saveItem(userId, productId, newQuantity);
            }
        }
        cart.updateQuantity(productId, newQuantity);
    }

    public double getTotal(Cart cart) {
        if (cart == null) {
            return 0.0;
        }
        return cart.calculateTotal();
    }

    public void clearCart(Cart cart) {
        if (cart != null) {
            int userId = persistentOwnerId(cart);
            if (userId > 0) {
                cartRepository.clear(userId);
            }
            clearInMemory(cart);
        }
    }

    public void clearPersistedCart(Cart cart, Connection connection) {
        if (cart != null) {
            int userId = persistentOwnerId(cart);
            if (userId > 0) {
                cartRepository.clear(userId, connection);
            }
        }
    }

    public void clearPersistedCartForUser(int userId, Connection connection) {
        if (userId > 0) {
            cartRepository.clear(userId, connection);
        }
    }

    public void clearInMemory(Cart cart) {
        if (cart != null) {
            cart.clear();
        }
    }

    private int persistentOwnerId(Cart cart) {
        Customer owner = cart.getOwner();
        return owner == null ? 0 : owner.getUserId();
    }

    /**
     * Validates that the cart is ready for checkout.
     *
     * @param cart the cart to validate
     * @throws EmptyCartException if the cart is null or contains no items
     */
    public void validateNotEmpty(Cart cart) throws EmptyCartException {
        if (cart == null || cart.isEmpty()) {
            throw new EmptyCartException("Checkout cannot proceed: Shopping cart is empty.");
        }
    }
}
