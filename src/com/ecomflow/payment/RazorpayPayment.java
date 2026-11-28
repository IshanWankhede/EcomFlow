package com.ecomflow.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.ecomflow.exceptions.PaymentGatewayException;
import com.ecomflow.interfaces.Payment;
import com.ecomflow.payment.RazorpayClient.PaymentLink;

public final class RazorpayPayment implements Payment {
    private final RazorpayClient client;

    public RazorpayPayment() {
        this.client = null;
    }

    public RazorpayPayment(RazorpayClient client) {
        if (client == null) {
            throw new IllegalArgumentException("Razorpay client cannot be null.");
        }
        this.client = client;
    }

    @Override
    public PaymentResult pay(double amount) {
        if (!Double.isFinite(amount) || amount <= 0) {
            throw new IllegalArgumentException("Razorpay payment amount must be greater than zero.");
        }

        long amountInPaise = BigDecimal.valueOf(amount)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        String referenceId = "EF-" + UUID.randomUUID();
        long expireByEpoch = Instant.now()
                .plus(RazorpayClient.LINK_EXPIRY_MINUTES, ChronoUnit.MINUTES)
                .getEpochSecond();
        RazorpayClient activeClient = client == null ? new RazorpayClient() : client;
        PaymentLink link = activeClient.createPaymentLink(
                amountInPaise, referenceId, "EcomFlow checkout payment", expireByEpoch);

        return new PaymentResult(
                PaymentResult.Status.PENDING,
                referenceId,
                "Razorpay payment link created.",
                link.getId(),
                link.getShortUrl());
    }

    @Override
    public void refund(double amount) {
        throw new PaymentGatewayException("Razorpay refunds are not supported by the payment link integration.");
    }
}
