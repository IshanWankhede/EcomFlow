package com.ecomflow.payment;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.ecomflow.exceptions.PaymentGatewayException;

public final class RazorpaySmokeTest {
    private RazorpaySmokeTest() {
    }

    public static void main(String[] args) {
        try {
            RazorpayClient client = new RazorpayClient();
            String referenceId = "EF-" + UUID.randomUUID();
            long expireByEpoch = Instant.now()
                    .plus(RazorpayClient.LINK_EXPIRY_MINUTES, ChronoUnit.MINUTES)
                    .getEpochSecond();

            RazorpayClient.PaymentLink created = client.createPaymentLink(
                    1000, referenceId, "EcomFlow ₹10 smoke test", expireByEpoch);
            System.out.println("Payment URL: " + created.getShortUrl());
            System.out.println("Created status: " + created.getStatus());

            RazorpayClient.PaymentLink fetched = client.fetchPaymentLink(created.getId());
            System.out.println("Fetched status: " + fetched.getStatus());

            RazorpayClient.PaymentLink cancelled = client.cancelPaymentLink(created.getId());
            System.out.println("Cancelled status: " + cancelled.getStatus());
        } catch (PaymentGatewayException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }
}
