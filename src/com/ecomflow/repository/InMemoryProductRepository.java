package com.ecomflow.repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ecomflow.model.Product;

public class InMemoryProductRepository implements ProductRepository {
    private final Map<Integer, Product> productsById = new HashMap<>();
    private int nextProductId = 5001;

    @Override
    public boolean addProduct(Product product) {
        if (product == null) return false;
        assignIdIfNeeded(product);
        productsById.put(product.getProductId(), product);
        return true;
    }

    @Override
    public boolean update(Product product) {
        if (product == null || !productsById.containsKey(product.getProductId())) return false;
        productsById.put(product.getProductId(), product);
        return true;
    }

    @Override
    public boolean updateStock(int productId, int newStock) {
        Product product = productsById.get(productId);
        if (product == null) return false;
        product.setStock(newStock);
        return true;
    }

    @Override
    public Product getProductById(int productId) {
        return productsById.get(productId);
    }

    @Override
    public boolean removeProduct(int productId) {
        return productsById.remove(productId) != null;
    }

    @Override
    public List<Product> getAllProducts() {
        return new ArrayList<>(productsById.values());
    }

    private void assignIdIfNeeded(Product product) {
        if (product.getProductId() <= 0) {
            while (productsById.containsKey(nextProductId)) {
                nextProductId++;
            }
            product.assignProductIdFromRepository(nextProductId++);
        } else {
            nextProductId = Math.max(nextProductId, product.getProductId() + 1);
        }
    }
}
