package com.ecomflow.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.model.Address;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Order;
import com.ecomflow.model.OrderItem;
import com.ecomflow.model.User;

public class JdbcOrderRepository implements OrderRepository {
    private final UserRepository userRepository;

    public JdbcOrderRepository() {
        this(new JdbcUserRepository());
    }

    public JdbcOrderRepository(UserRepository userRepository) {
        if (userRepository == null) {
            throw new IllegalArgumentException("UserRepository cannot be null.");
        }
        this.userRepository = userRepository;
    }

    @Override
    public boolean addOrder(Order order) {
        if (order == null) return false;

        try (Connection connection = DBConnection.get()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            Exception failure = null;
            try {
                connection.setAutoCommit(false);
                boolean added = addOrder(order, connection);
                connection.commit();
                return added;
            } catch (SQLException | RuntimeException e) {
                failure = e;
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            } finally {
                try {
                    connection.setAutoCommit(originalAutoCommit);
                } catch (SQLException restoreFailure) {
                    if (failure != null) {
                        failure.addSuppressed(restoreFailure);
                    } else {
                        throw new DataAccessException("Could not restore connection auto-commit.", restoreFailure);
                    }
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not save order: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean addOrder(Order order, Connection connection) {
        if (order == null) return false;

        String insertOrder = "INSERT INTO orders "
                + "(customer_id, total, status, placed_at, shipping_street, shipping_city, "
                + "shipping_state, shipping_pincode, shipping_country) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING order_id";
        String insertItem = "INSERT INTO order_items "
                + "(order_id, product_id, product_name, price_at_time, quantity) VALUES (?, ?, ?, ?, ?)";
        try {
            int generatedOrderId;
            try (PreparedStatement statement = connection.prepareStatement(insertOrder)) {
                Customer customer = order.getCustomer();
                if (customer == null) {
                    statement.setNull(1, Types.INTEGER);
                } else {
                    statement.setInt(1, customer.getUserId());
                }
                statement.setBigDecimal(2, BigDecimal.valueOf(order.getTotal()));
                if (order.getStatus() == null || order.getPlacedAt() == null) {
                    throw new IllegalArgumentException("Order status and placed date cannot be null.");
                }
                statement.setString(3, order.getStatus().name());
                statement.setTimestamp(4, Timestamp.valueOf(order.getPlacedAt()));
                Address shippingAddress = order.getShippingAddress();
                if (shippingAddress == null) {
                    for (int parameterIndex = 5; parameterIndex <= 9; parameterIndex++) {
                        statement.setNull(parameterIndex, Types.VARCHAR);
                    }
                } else {
                    statement.setString(5, shippingAddress.getStreet());
                    statement.setString(6, shippingAddress.getCity());
                    statement.setString(7, shippingAddress.getState());
                    statement.setString(8, shippingAddress.getPincode());
                    statement.setString(9, shippingAddress.getCountry());
                }
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        throw new SQLException("Order insert returned no generated ID.");
                    }
                    generatedOrderId = result.getInt("order_id");
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(insertItem)) {
                for (OrderItem item : order.getItems()) {
                    statement.setInt(1, generatedOrderId);
                    statement.setInt(2, item.getProductId());
                    statement.setString(3, item.getProductName());
                    statement.setBigDecimal(4, BigDecimal.valueOf(item.getPriceAtOrderTime()));
                    statement.setInt(5, item.getQuantity());
                    statement.executeUpdate();
                }
            }
            order.assignOrderIdFromRepository(generatedOrderId);
            return true;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save order: " + e.getMessage(), e);
        }
    }

    @Override
    public Order getOrderById(int orderId) {
        try (Connection connection = DBConnection.get()) {
            return getOrderById(orderId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not get order: " + e.getMessage(), e);
        }
    }

    @Override
    public Order getOrderById(int orderId, Connection connection) {
        String sql = "SELECT order_id, customer_id, total, status, placed_at, "
                + "shipping_street, shipping_city, shipping_state, shipping_pincode, shipping_country "
                + "FROM orders WHERE order_id = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, orderId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? mapRow(result, connection) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get order: " + e.getMessage(), e);
        }
    }

    @Override
    public List<Order> getAllOrders() {
        return getOrders("SELECT order_id FROM orders ORDER BY order_id", null);
    }

    @Override
    public List<Order> getOrdersByCustomer(int customerId) {
        return getOrders("SELECT order_id FROM orders WHERE customer_id = ? ORDER BY order_id", customerId);
    }

    @Override
    public boolean updateStatus(int orderId, OrderStatus status) {
        try (Connection connection = DBConnection.get()) {
            return updateStatus(orderId, status, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not update order status: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateStatus(int orderId, OrderStatus status, Connection connection) {
        if (status == null) {
            throw new IllegalArgumentException("Order status cannot be null.");
        }
        String sql = "UPDATE orders SET status = ? WHERE order_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, orderId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update order status: " + e.getMessage(), e);
        }
    }

    private List<Order> getOrders(String sql, Integer customerId) {
        List<Integer> orderIds = new ArrayList<>();
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (customerId != null) {
                statement.setInt(1, customerId);
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    orderIds.add(result.getInt("order_id"));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get orders: " + e.getMessage(), e);
        }

        List<Order> orders = new ArrayList<>();
        for (int orderId : orderIds) {
            Order order = getOrderById(orderId);
            if (order != null) {
                orders.add(order);
            }
        }
        return orders;
    }

    private Order mapRow(ResultSet result, Connection connection) throws SQLException {
        int orderId = result.getInt("order_id");
        int customerId = result.getInt("customer_id");
        Customer customer = null;
        if (!result.wasNull()) {
            User user = userRepository.getUserByIdForOrder(customerId, connection);
            if (user instanceof Customer foundCustomer) {
                customer = foundCustomer;
            }
        }

        String statusText = result.getString("status");
        if (statusText == null) {
            throw new SQLException("Order status is missing for order " + orderId + ".");
        }
        OrderStatus status;
        try {
            status = OrderStatus.valueOf(statusText);
        } catch (IllegalArgumentException e) {
            throw new SQLException("Unknown order status for order " + orderId + ".", e);
        }
        Timestamp placedAt = result.getTimestamp("placed_at");
        Address shippingAddress = readShippingAddress(result);
        return new Order(
                orderId,
                customer,
                loadItems(orderId, connection),
                result.getBigDecimal("total").doubleValue(),
                status,
                placedAt == null ? null : placedAt.toLocalDateTime(),
                shippingAddress);
    }

    private Address readShippingAddress(ResultSet result) throws SQLException {
        String street = result.getString("shipping_street");
        String city = result.getString("shipping_city");
        String state = result.getString("shipping_state");
        String pincode = result.getString("shipping_pincode");
        String country = result.getString("shipping_country");
        if (street == null && city == null && state == null && pincode == null && country == null) {
            return null;
        }
        return new Address(street, city, state, pincode, country);
    }

    private List<OrderItem> loadItems(int orderId, Connection connection) throws SQLException {
        String sql = "SELECT product_id, product_name, price_at_time, quantity "
                + "FROM order_items WHERE order_id = ? ORDER BY item_id";
        List<OrderItem> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, orderId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    items.add(new OrderItem(
                            result.getInt("product_id"),
                            result.getString("product_name"),
                            result.getBigDecimal("price_at_time").doubleValue(),
                            result.getInt("quantity")));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get order items: " + e.getMessage(), e);
        }
        return items;
    }
}
