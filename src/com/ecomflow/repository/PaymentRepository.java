package com.ecomflow.repository;

import java.sql.Connection;
import java.util.List;

import com.ecomflow.enums.PaymentStatus;
import com.ecomflow.model.PaymentRecord;

public interface PaymentRepository {
    int save(PaymentRecord payment);

    int save(PaymentRecord payment, Connection connection);

    boolean updateStatus(int paymentId, PaymentStatus status);

    boolean updateStatus(int paymentId, PaymentStatus status, Connection connection);

    boolean updateRazorpayLinkId(int paymentId, String linkId);

    boolean updateRazorpayLinkId(int paymentId, String linkId, Connection connection);

    List<PaymentRecord> findByOrderId(int orderId);

    List<PaymentRecord> findByOrderId(int orderId, Connection connection);

    PaymentRecord findByLinkId(String linkId);

    PaymentRecord findByLinkId(String linkId, Connection connection);

    List<PaymentRecord> findPendingOlderThan(int minutes);

    List<PaymentRecord> findPendingOlderThan(int minutes, Connection connection);
}
