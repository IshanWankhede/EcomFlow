package com.ecomflow.payment;

import com.ecomflow.model.Invoice;

public final class PaymentResult {
    public enum Status {
        SUCCESS,
        PENDING,
        FAILED
    }

    private final Status status;
    private final String referenceId;
    private final String message;
    private final String gatewayPaymentId;
    private final String paymentUrl;
    private final Invoice invoice;

    public PaymentResult(Status status, String referenceId, String message) {
        this(status, referenceId, message, null, null, null);
    }

    public PaymentResult(
            Status status, String referenceId, String message, String gatewayPaymentId, String paymentUrl) {
        this(status, referenceId, message, gatewayPaymentId, paymentUrl, null);
    }

    public PaymentResult(
            Status status,
            String referenceId,
            String message,
            String gatewayPaymentId,
            String paymentUrl,
            Invoice invoice) {
        if (status == null) {
            throw new IllegalArgumentException("Payment result status cannot be null.");
        }
        if (referenceId == null || referenceId.isBlank()) {
            throw new IllegalArgumentException("Payment reference ID cannot be blank.");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Payment result message cannot be blank.");
        }
        this.status = status;
        this.referenceId = referenceId;
        this.message = message;
        this.gatewayPaymentId = gatewayPaymentId;
        this.paymentUrl = paymentUrl;
        this.invoice = invoice;
    }

    public Status getStatus() {
        return status;
    }

    public String getReferenceId() {
        return referenceId;
    }

    public String getMessage() {
        return message;
    }

    public String getGatewayPaymentId() {
        return gatewayPaymentId;
    }

    public String getPaymentUrl() {
        return paymentUrl;
    }

    public Invoice getInvoice() {
        return invoice;
    }
}
