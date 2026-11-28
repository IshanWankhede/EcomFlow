package com.ecomflow.interfaces;

import com.ecomflow.payment.PaymentResult;

public interface Payment {
    // Payment strategies share one result type so callers can handle outcomes polymorphically.
    PaymentResult pay(double amount);
    void refund(double amount);
}
