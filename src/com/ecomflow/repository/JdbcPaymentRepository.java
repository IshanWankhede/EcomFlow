package com.ecomflow.repository;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.enums.PaymentStatus;
import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.model.PaymentRecord;

public class JdbcPaymentRepository implements PaymentRepository {
    @Override
    public int save(PaymentRecord payment) {
        try (Connection connection = DBConnection.get()) {
            return save(payment, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not save payment: " + e.getMessage(), e);
        }
    }

    @Override
    public int save(PaymentRecord payment, Connection connection) {
        if (payment == null) {
            throw new IllegalArgumentException("Payment record cannot be null.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }

        String sql = "INSERT INTO payments "
                + "(order_id, method, razorpay_link_id, reference_id, status, amount) "
                + "VALUES (?, ?, ?, ?, ?, ?) RETURNING payment_id";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, payment.getOrderId());
            statement.setString(2, payment.getMethod().name());
            if (payment.getRazorpayLinkId() == null) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(3, payment.getRazorpayLinkId());
            }
            statement.setString(4, payment.getReferenceId());
            statement.setString(5, payment.getStatus().name());
            statement.setBigDecimal(6, BigDecimal.valueOf(payment.getAmount()));
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("Payment insert returned no generated ID.");
                }
                return result.getInt("payment_id");
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not save payment: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateStatus(int paymentId, PaymentStatus status) {
        try (Connection connection = DBConnection.get()) {
            return updateStatus(paymentId, status, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not update payment status: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateStatus(int paymentId, PaymentStatus status, Connection connection) {
        if (paymentId <= 0) {
            throw new IllegalArgumentException("Payment ID must be positive.");
        }
        if (status == null) {
            throw new IllegalArgumentException("Payment status cannot be null.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }

        String sql = "UPDATE payments SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE payment_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, paymentId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update payment status: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateRazorpayLinkId(int paymentId, String linkId) {
        try (Connection connection = DBConnection.get()) {
            return updateRazorpayLinkId(paymentId, linkId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not update Razorpay payment link: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateRazorpayLinkId(int paymentId, String linkId, Connection connection) {
        if (paymentId <= 0) {
            throw new IllegalArgumentException("Payment ID must be positive.");
        }
        if (linkId == null || linkId.isBlank() || linkId.length() > 50) {
            throw new IllegalArgumentException("Razorpay link ID must contain 1 to 50 characters.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }

        String sql = "UPDATE payments SET razorpay_link_id = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE payment_id = ? AND status = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, linkId);
            statement.setInt(2, paymentId);
            statement.setString(3, PaymentStatus.PENDING.name());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update Razorpay payment link: " + e.getMessage(), e);
        }
    }

    @Override
    public List<PaymentRecord> findByOrderId(int orderId) {
        try (Connection connection = DBConnection.get()) {
            return findByOrderId(orderId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not find payments for order: " + e.getMessage(), e);
        }
    }

    @Override
    public List<PaymentRecord> findByOrderId(int orderId, Connection connection) {
        if (orderId <= 0) {
            throw new IllegalArgumentException("Order ID must be positive.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }
        return queryPayments(
                "SELECT payment_id, order_id, method, razorpay_link_id, reference_id, status, amount, "
                        + "created_at, updated_at FROM payments WHERE order_id = ? ORDER BY payment_id",
                statement -> statement.setInt(1, orderId),
                connection);
    }

    @Override
    public PaymentRecord findByLinkId(String linkId) {
        try (Connection connection = DBConnection.get()) {
            return findByLinkId(linkId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not find payment by Razorpay link: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentRecord findByLinkId(String linkId, Connection connection) {
        if (linkId == null || linkId.isBlank()) {
            throw new IllegalArgumentException("Razorpay link ID cannot be blank.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }
        List<PaymentRecord> payments = queryPayments(
                "SELECT payment_id, order_id, method, razorpay_link_id, reference_id, status, amount, "
                        + "created_at, updated_at FROM payments WHERE razorpay_link_id = ? ORDER BY payment_id DESC LIMIT 1",
                statement -> statement.setString(1, linkId),
                connection);
        return payments.isEmpty() ? null : payments.get(0);
    }

    @Override
    public List<PaymentRecord> findPendingOlderThan(int minutes) {
        try (Connection connection = DBConnection.get()) {
            return findPendingOlderThan(minutes, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not find stale pending payments: " + e.getMessage(), e);
        }
    }

    @Override
    public List<PaymentRecord> findPendingOlderThan(int minutes, Connection connection) {
        if (minutes < 0) {
            throw new IllegalArgumentException("Age in minutes cannot be negative.");
        }
        if (connection == null) {
            throw new IllegalArgumentException("Database connection cannot be null.");
        }
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(minutes);
        return queryPayments(
                "SELECT payment_id, order_id, method, razorpay_link_id, reference_id, status, amount, "
                        + "created_at, updated_at FROM payments WHERE status = ? AND created_at <= ? "
                        + "ORDER BY created_at",
                statement -> {
                    statement.setString(1, PaymentStatus.PENDING.name());
                    statement.setTimestamp(2, Timestamp.valueOf(cutoff));
                },
                connection);
    }

    private List<PaymentRecord> queryPayments(
            String sql, StatementBinder binder, Connection connection) {
        List<PaymentRecord> payments = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    payments.add(mapRow(result));
                }
            }
            return payments;
        } catch (SQLException e) {
            throw new DataAccessException("Could not query payments: " + e.getMessage(), e);
        }
    }

    private PaymentRecord mapRow(ResultSet result) throws SQLException {
        try {
            Timestamp createdAt = result.getTimestamp("created_at");
            Timestamp updatedAt = result.getTimestamp("updated_at");
            return new PaymentRecord(
                    result.getInt("payment_id"),
                    result.getInt("order_id"),
                    PaymentRecord.Method.valueOf(result.getString("method")),
                    result.getString("razorpay_link_id"),
                    result.getString("reference_id"),
                    PaymentStatus.valueOf(result.getString("status")),
                    result.getBigDecimal("amount").doubleValue(),
                    createdAt == null ? null : createdAt.toLocalDateTime(),
                    updatedAt == null ? null : updatedAt.toLocalDateTime());
        } catch (IllegalArgumentException e) {
            throw new SQLException("Payment row contains an unknown method or status.", e);
        }
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
