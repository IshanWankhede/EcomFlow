package com.ecomflow.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.model.Category;
import com.ecomflow.model.Clothing;
import com.ecomflow.model.Electronics;
import com.ecomflow.model.Grocery;
import com.ecomflow.model.Product;

public class JdbcProductRepository implements ProductRepository {
    private static final String PRODUCT_COLUMNS =
            "product_id, type, name, price, stock, category_id, image_url, "
                    + "brand, warranty_months, size, material, expiry_date";
    private static final String PRODUCT_FIELDS =
            "type, name, price, stock, category_id, image_url, brand, warranty_months, size, material, expiry_date";

    private final CategoryRepository categoryRepository;

    public JdbcProductRepository() {
        this(new JdbcCategoryRepository());
    }

    public JdbcProductRepository(CategoryRepository categoryRepository) {
        if (categoryRepository == null) {
            throw new IllegalArgumentException("CategoryRepository cannot be null.");
        }
        this.categoryRepository = categoryRepository;
    }

    @Override
    public boolean addProduct(Product product) {
        if (product == null) return false;

        String sql = "INSERT INTO products (" + PRODUCT_FIELDS + ") "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING product_id";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindProductFields(statement, product);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Product insert returned no generated ID.");
                }
                product.assignProductIdFromRepository(result.getInt("product_id"));
                return true;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not add product: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean update(Product product) {
        if (product == null) return false;

        String sql = "UPDATE products SET type = ?, name = ?, price = ?, stock = ?, category_id = ?, "
                + "image_url = ?, brand = ?, warranty_months = ?, size = ?, material = ?, expiry_date = ? "
                + "WHERE product_id = ?";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindProductFields(statement, product);
            statement.setInt(12, product.getProductId());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update product: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateStock(int productId, int newStock) {
        try (Connection connection = DBConnection.get()) {
            return updateStock(productId, newStock, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not update product stock: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateStock(int productId, int newStock, Connection connection) {
        String sql = "UPDATE products SET stock = ? WHERE product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, newStock);
            statement.setInt(2, productId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update product stock: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean decrementStock(int productId, int quantity, Connection connection) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Stock deduction must be positive.");
        }
        String sql = "UPDATE products SET stock = stock - ? "
                + "WHERE product_id = ? AND stock >= ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setInt(2, productId);
            statement.setInt(3, quantity);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not deduct product stock: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean restoreStock(int productId, int quantity, Connection connection) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Stock restoration must be positive.");
        }
        String sql = "UPDATE products SET stock = stock + ? WHERE product_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setInt(2, productId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not restore product stock: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean removeProduct(int productId) {
        String sql = "DELETE FROM products WHERE product_id = ?";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, productId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not remove product: " + e.getMessage(), e);
        }
    }

    @Override
    public List<Product> getAllProducts() {
        String sql = "SELECT " + PRODUCT_COLUMNS + " FROM products ORDER BY product_id";
        List<Product> products = new ArrayList<>();
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                products.add(mapRow(result));
            }
            return products;
        } catch (SQLException e) {
            throw new DataAccessException("Could not get products: " + e.getMessage(), e);
        }
    }

    @Override
    public Product getProductById(int productId) {
        String sql = "SELECT " + PRODUCT_COLUMNS + " FROM products WHERE product_id = ?";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, productId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? mapRow(result) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get product: " + e.getMessage(), e);
        }
    }

    private Product mapRow(ResultSet result) throws SQLException {
        int productId = result.getInt("product_id");
        String name = result.getString("name");
        double price = result.getBigDecimal("price").doubleValue();
        int stock = result.getInt("stock");
        int categoryId = result.getInt("category_id");
        Category category = result.wasNull() ? null : categoryRepository.getCategoryById(categoryId);
        String imageUrl = result.getString("image_url");
        String type = result.getString("type");
        if (type == null) {
            throw new SQLException("Product type is missing for product " + productId + ".");
        }

        return switch (type) {
            case "ELECTRONICS" -> new Electronics(
                    productId,
                    name,
                    price,
                    stock,
                    category,
                    result.getString("brand"),
                    nullableInt(result, "warranty_months"),
                    imageUrl);
            case "CLOTHING" -> new Clothing(
                    productId,
                    name,
                    price,
                    stock,
                    category,
                    result.getString("size"),
                    result.getString("material"),
                    imageUrl);
            case "GROCERY" -> {
                Date expiryDate = result.getDate("expiry_date");
                if (expiryDate == null) {
                    throw new SQLException("Grocery product " + productId + " has no expiry date.");
                }
                yield new Grocery(productId, name, price, stock, category, expiryDate.toLocalDate(), imageUrl);
            }
            default -> throw new SQLException("Unsupported product type in database: " + type);
        };
    }

    private static int nullableInt(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? 0 : value;
    }

    private static void bindProductFields(PreparedStatement statement, Product product) throws SQLException {
        statement.setString(1, typeFor(product));
        statement.setString(2, product.getName());
        statement.setBigDecimal(3, BigDecimal.valueOf(product.getPrice()));
        statement.setInt(4, product.getStock());

        Category category = product.getCategory();
        if (category == null) {
            statement.setNull(5, Types.INTEGER);
        } else {
            statement.setInt(5, category.getCategoryId());
        }

        statement.setString(6, product.getImageUrl());
        if (product instanceof Electronics electronics) {
            statement.setString(7, electronics.getBrand());
            statement.setInt(8, electronics.getWarrantyMonths());
            statement.setNull(9, Types.VARCHAR);
            statement.setNull(10, Types.VARCHAR);
            statement.setNull(11, Types.DATE);
        } else if (product instanceof Clothing clothing) {
            statement.setNull(7, Types.VARCHAR);
            statement.setNull(8, Types.INTEGER);
            statement.setString(9, clothing.getSize());
            statement.setString(10, clothing.getMaterial());
            statement.setNull(11, Types.DATE);
        } else if (product instanceof Grocery grocery) {
            statement.setNull(7, Types.VARCHAR);
            statement.setNull(8, Types.INTEGER);
            statement.setNull(9, Types.VARCHAR);
            statement.setNull(10, Types.VARCHAR);
            statement.setDate(11, Date.valueOf(grocery.getExpiryDate()));
        }
    }

    private static String typeFor(Product product) {
        if (product instanceof Electronics) return "ELECTRONICS";
        if (product instanceof Clothing) return "CLOTHING";
        if (product instanceof Grocery) return "GROCERY";
        throw new IllegalArgumentException("Unsupported product subtype: " + product.getClass().getName());
    }
}
