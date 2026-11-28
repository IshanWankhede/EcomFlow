package com.ecomflow.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.exceptions.DataAccessException;

public class JdbcCartRepository implements CartRepository {
    @Override
    public List<ItemQuantity> loadItems(int userId) {
        try (Connection connection = DBConnection.get()) {
            return loadItems(userId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not load cart items: " + e.getMessage(), e);
        }
    }

    @Override
    public List<ItemQuantity> loadItems(int userId, Connection connection) {
        String sql = "SELECT product_id, quantity FROM cart_items WHERE user_id = ? ORDER BY added_at, product_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                List<ItemQuantity> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new ItemQuantity(result.getInt("product_id"), result.getInt("quantity")));
                }
                return items;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not load cart items: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean saveItem(int userId, int productId, int quantity) {
        try (Connection connection = DBConnection.get()) {
            return saveItem(userId, productId, quantity, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not save cart item: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean saveItem(int userId, int productId, int quantity, Connection connection) {
        if (userId <= 0 || productId <= 0 || quantity <= 0) {
            throw new IllegalArgumentException("Cart owner, product, and quantity must be positive.");
        }
        String sql = "INSERT INTO cart_items (user_id, product_id, quantity) VALUES (?, ?, ?) "
                + "ON CONFLICT (user_id, product_id) DO UPDATE SET quantity = EXCLUDED.quantity";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setInt(2, productId);
            statement.setInt(3, quantity);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save cart item: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean removeItem(int userId, int productId) {
        try (Connection connection = DBConnection.get()) {
            return removeItem(userId, productId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not remove cart item: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean removeItem(int userId, int productId, Connection connection) {
        String sql = "DELETE FROM cart_items WHERE user_id = ? AND product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setInt(2, productId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not remove cart item: " + e.getMessage(), e);
        }
    }

    @Override
    public void clear(int userId) {
        try (Connection connection = DBConnection.get()) {
            clear(userId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not clear cart: " + e.getMessage(), e);
        }
    }

    @Override
    public void clear(int userId, Connection connection) {
        String sql = "DELETE FROM cart_items WHERE user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not clear cart: " + e.getMessage(), e);
        }
    }
}
