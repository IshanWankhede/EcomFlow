package com.ecomflow.repository;

import java.sql.Connection;
import java.util.List;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.model.Order;

public interface OrderRepository {
    boolean addOrder(Order order);

    default boolean addOrder(Order order, Connection connection) {
        return addOrder(order);
    }

    Order getOrderById(int orderId);

    default Order getOrderById(int orderId, Connection connection) {
        return getOrderById(orderId);
    }

    List<Order> getAllOrders();

    List<Order> getOrdersByCustomer(int customerId);

    boolean updateStatus(int orderId, OrderStatus status);

    default boolean updateStatus(int orderId, OrderStatus status, Connection connection) {
        return updateStatus(orderId, status);
    }
}
