package com.ecomflow.service;

import com.ecomflow.exceptions.InsufficientStockException;
import com.ecomflow.exceptions.ProductNotFoundException;
import com.ecomflow.model.Product;
import com.ecomflow.repository.ProductRepository;

public class InventoryService {
    private final ProductRepository productRepository;

    public InventoryService(ProductRepository productRepository) {
        if (productRepository == null) {
            throw new IllegalArgumentException("ProductRepository cannot be null.");
        }
        this.productRepository = productRepository;
    }

    public void addStock(int productId, int quantity) throws ProductNotFoundException {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Stock to add must be positive. Received: " + quantity);
        }
        Product product = getProduct(productId);
        updateStock(product, product.getStock() + quantity);
    }

    public void removeStock(int productId, int quantity) throws ProductNotFoundException, InsufficientStockException {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Stock to remove must be positive. Received: " + quantity);
        }
        Product product = getProduct(productId);
        if (product.getStock() < quantity) {
            throw new InsufficientStockException(String.format(
                    "Insufficient stock for '%s' (ID #%d). Requested: %d, Available: %d",
                    product.getName(), productId, quantity, product.getStock()));
        }
        updateStock(product, product.getStock() - quantity);
    }

    public int getStockLevel(int productId) throws ProductNotFoundException {
        return getProduct(productId).getStock();
    }

    public boolean hasSufficientStock(int productId, int requestedQty) throws ProductNotFoundException {
        return getProduct(productId).getStock() >= requestedQty;
    }

    private Product getProduct(int productId) throws ProductNotFoundException {
        Product product = productRepository.getProductById(productId);
        if (product == null) {
            throw new ProductNotFoundException("Cannot adjust inventory: Product ID #" + productId + " does not exist.");
        }
        return product;
    }

    private void updateStock(Product product, int newStock) throws ProductNotFoundException {
        if (!productRepository.updateStock(product.getProductId(), newStock)) {
            throw new ProductNotFoundException(
                    "Cannot adjust inventory: Product ID #" + product.getProductId() + " does not exist.");
        }
        product.setStock(newStock);
    }
}
