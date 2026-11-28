package com.ecomflow.payment;

import java.util.UUID;

import com.ecomflow.interfaces.Payment;

public class UPIPayment implements Payment {
    private String upiId;

    public UPIPayment(String upiId) {
        if (upiId == null || !upiId.contains("@")) {
            throw new IllegalArgumentException("Invalid UPI ID format (must contain '@'): " + upiId);
        }
        this.upiId = upiId.trim();
    }

    @Override
    public PaymentResult pay(double amount) {
        String referenceId = "UPI-" + UUID.randomUUID();
        System.out.printf("[UPI Payment] Processing ₹%.2f via Virtual Payment Address (VPA): %s -> Transaction SUCCESS.%n",
                amount, upiId);
        return new PaymentResult(
                PaymentResult.Status.SUCCESS, referenceId, "Simulated UPI payment succeeded.");
    }

    @Override
    public void refund(double amount) {
        System.out.printf("[UPI Refund] Initiating refund of ₹%.2f back to VPA: %s -> Refund CREDITED.%n",
                amount, upiId);
    }

    public String getUpiId() {
        return upiId;
    }
}
