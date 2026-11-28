package com.ecomflow.payment;

import java.util.UUID;

import com.ecomflow.interfaces.Payment;

public class CashOnDelivery implements Payment {
    private boolean cashCollected;

    public CashOnDelivery() {
        this.cashCollected = false;
    }

    @Override
    public PaymentResult pay(double amount) {
        String referenceId = "COD-" + UUID.randomUUID();
        System.out.printf("[Cash On Delivery] Order placed with COD. ₹%.2f to be collected upon doorstep delivery.%n",
                amount);
        return new PaymentResult(
                PaymentResult.Status.PENDING, referenceId, "Cash will be collected on delivery.");
    }

    @Override
    public void refund(double amount) {
        if (cashCollected) {
            System.out.printf("[Cash On Delivery Refund] Cash refund of ₹%.2f initiated via delivery agent or bank transfer.%n",
                    amount);
        } else {
            System.out.println("[Cash On Delivery] Order cancelled prior to delivery. No physical cash was collected.");
        }
    }

    public boolean isCashCollected() {
        return cashCollected;
    }
}
