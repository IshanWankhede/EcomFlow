package com.ecomflow.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.model.Category;

public class JdbcCategoryRepository implements CategoryRepository {
    @Override
    public boolean addCategory(Category category) {
        if (category == null) return false;

        String sql = "INSERT INTO categories (name) VALUES (?) RETURNING category_id";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, category.getName());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Category insert returned no generated ID.");
                }
                category.assignCategoryIdFromRepository(result.getInt("category_id"));
                return true;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not add category: " + e.getMessage(), e);
        }
    }

    @Override
    public Category getCategoryById(int categoryId) {
        String sql = "SELECT category_id, name FROM categories WHERE category_id = ?";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, categoryId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next()
                        ? new Category(result.getInt("category_id"), result.getString("name"))
                        : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get category: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isCategoryNameTaken(String name) {
        if (name == null) return false;
        String sql = "SELECT 1 FROM categories WHERE LOWER(name) = LOWER(?)";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name.trim());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not check category name: " + e.getMessage(), e);
        }
    }

    @Override
    public List<Category> getAllCategories() {
        String sql = "SELECT category_id, name FROM categories ORDER BY category_id";
        List<Category> categories = new ArrayList<>();
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                categories.add(new Category(result.getInt("category_id"), result.getString("name")));
            }
            return categories;
        } catch (SQLException e) {
            throw new DataAccessException("Could not get categories: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean removeCategory(int categoryId) {
        String sql = "DELETE FROM categories WHERE category_id = ?";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, categoryId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not remove category: " + e.getMessage(), e);
        }
    }
}
