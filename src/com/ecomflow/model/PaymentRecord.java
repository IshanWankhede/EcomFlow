package com.ecomflow.model;

import java.time.LocalDateTime;

import com.ecomflow.enums.PaymentStatus;

// Encapsulates and validates one persisted payment attempt, separate from a payment strategy.
public final class PaymentRecord {
    public enum Method {
        UPI,
        CARD,
        COD,
        RAZORPAY
    }

    private final int paymentId;
    private final int orderId;
    private final Method method;
    private final String razorpayLinkId;
    private final String referenceId;
    private final PaymentStatus status;
    private final double amount;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;

    public PaymentRecord(
            int orderId,
            Method method,
            String razorpayLinkId,
            String referenceId,
            PaymentStatus status,
            double amount) {
        this(0, orderId, method, razorpayLinkId, referenceId, status, amount, LocalDateTime.now(), null);
    }

    public PaymentRecord(
            int paymentId,
            int orderId,
            Method method,
            String razorpayLinkId,
            String referenceId,
            PaymentStatus status,
            double amount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
        if (paymentId < 0) {
            throw new IllegalArgumentException("Payment ID cannot be negative.");
        }
        if (orderId <= 0) {
            throw new IllegalArgumentException("Order ID must be positive.");
        }
        if (method == null) {
            throw new IllegalArgumentException("Payment method cannot be null.");
        }
        if (razorpayLinkId != null && razorpayLinkId.length() > 50) {
            throw new IllegalArgumentException("Razorpay link ID cannot exceed 50 characters.");
        }
        if (referenceId == null || referenceId.isBlank() || referenceId.length() > 40) {
            throw new IllegalArgumentException("Payment reference ID must contain 1 to 40 characters.");
        }
        if (status == null) {
            throw new IllegalArgumentException("Payment status cannot be null.");
        }
        if (!Double.isFinite(amount) || amount < 0) {
            throw new IllegalArgumentException("Payment amount must be a non-negative finite value.");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Payment creation time cannot be null.");
        }

        this.paymentId = paymentId;
        this.orderId = orderId;
        this.method = method;
        this.razorpayLinkId = razorpayLinkId;
        this.referenceId = referenceId;
        this.status = status;
        this.amount = amount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getPaymentId() {
        return paymentId;
    }

    public int getOrderId() {
        return orderId;
    }

    public Method getMethod() {
        return method;
    }

    public String getRazorpayLinkId() {
        return razorpayLinkId;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public double getAmount() {
        return amount;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
