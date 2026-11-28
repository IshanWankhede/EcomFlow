package com.ecomflow.repository;

import java.sql.Connection;
import java.util.List;

public interface CartRepository {
    record ItemQuantity(int productId, int quantity) {
        public ItemQuantity {
            if (productId <= 0 || quantity <= 0) {
                throw new IllegalArgumentException("Cart item product ID and quantity must be positive.");
            }
        }
    }

    List<ItemQuantity> loadItems(int userId);

    List<ItemQuantity> loadItems(int userId, Connection connection);

    boolean saveItem(int userId, int productId, int quantity);

    boolean saveItem(int userId, int productId, int quantity, Connection connection);

    default boolean upsert(int userId, int productId, int quantity) {
        return saveItem(userId, productId, quantity);
    }

    default boolean upsert(int userId, int productId, int quantity, Connection connection) {
        return saveItem(userId, productId, quantity, connection);
    }

    boolean removeItem(int userId, int productId);

    boolean removeItem(int userId, int productId, Connection connection);

    void clear(int userId);

    void clear(int userId, Connection connection);
}
