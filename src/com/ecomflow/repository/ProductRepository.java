package com.ecomflow.repository;

import java.sql.Connection;
import java.util.List;

import com.ecomflow.model.Product;

public interface ProductRepository {
    boolean addProduct(Product product);

    boolean update(Product product);

    boolean updateStock(int productId, int newStock);

    // Connection overloads let OrderService share one transaction across order and stock writes.
    default boolean updateStock(int productId, int newStock, Connection connection) {
        return updateStock(productId, newStock);
    }

    default boolean decrementStock(int productId, int quantity, Connection connection) {
        Product product = getProductById(productId);
        if (product == null || quantity <= 0 || product.getStock() < quantity) {
            return false;
        }
        return updateStock(productId, product.getStock() - quantity);
    }

    default boolean restoreStock(int productId, int quantity, Connection connection) {
        Product product = getProductById(productId);
        if (product == null || quantity <= 0) {
            return false;
        }
        return updateStock(productId, product.getStock() + quantity);
    }

    Product getProductById(int productId);

    boolean removeProduct(int productId);

    List<Product> getAllProducts();
}
