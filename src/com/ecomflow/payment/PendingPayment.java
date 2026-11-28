package com.ecomflow.payment;

import java.time.Instant;

public final class PendingPayment {
    private final int orderId;
    private final int paymentId;
    private final String linkId;
    private final String shortUrl;
    private final long amountInPaise;
    private final Instant expiresAt;

    public PendingPayment(
            int orderId,
            int paymentId,
            String linkId,
            String shortUrl,
            long amountInPaise,
            Instant expiresAt) {
        if (orderId <= 0 || paymentId <= 0) {
            throw new IllegalArgumentException("Order and payment IDs must be positive.");
        }
        if (linkId == null || linkId.isBlank()) {
            throw new IllegalArgumentException("Payment link ID cannot be blank.");
        }
        if (shortUrl == null || shortUrl.isBlank()) {
            throw new IllegalArgumentException("Payment short URL cannot be blank.");
        }
        if (amountInPaise <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive paise.");
        }
        if (expiresAt == null) {
            throw new IllegalArgumentException("Payment link expiry cannot be null.");
        }
        this.orderId = orderId;
        this.paymentId = paymentId;
        this.linkId = linkId;
        this.shortUrl = shortUrl;
        this.amountInPaise = amountInPaise;
        this.expiresAt = expiresAt;
    }

    public int getOrderId() {
        return orderId;
    }

    public int getPaymentId() {
        return paymentId;
    }

    public String getLinkId() {
        return linkId;
    }

    public String getShortUrl() {
        return shortUrl;
    }

    public long getAmountInPaise() {
        return amountInPaise;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
