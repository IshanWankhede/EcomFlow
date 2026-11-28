package com.ecomflow.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.ecomflow.enums.OrderStatus;
import com.ecomflow.model.Order;

public class InMemoryOrderRepository implements OrderRepository {
    private final List<Order> orderHistory = new ArrayList<>();
    private int nextOrderId = 7001;

    @Override
    public boolean addOrder(Order order) {
        if (order == null) return false;
        if (order.getOrderId() <= 0) {
            order.assignOrderIdFromRepository(nextOrderId++);
        } else {
            nextOrderId = Math.max(nextOrderId, order.getOrderId() + 1);
        }
        return orderHistory.add(order);
    }

    @Override
    public Order getOrderById(int orderId) {
        for (Order order : orderHistory) {
            if (order.getOrderId() == orderId) {
                return order;
            }
        }
        return null;
    }

    @Override
    public List<Order> getAllOrders() {
        return Collections.unmodifiableList(orderHistory);
    }

    @Override
    public List<Order> getOrdersByCustomer(int customerId) {
        List<Order> result = new ArrayList<>();
        for (Order order : orderHistory) {
            if (order.getCustomer() != null && order.getCustomer().getUserId() == customerId) {
                result.add(order);
            }
        }
        return result;
    }

    @Override
    public boolean updateStatus(int orderId, OrderStatus status) {
        Order order = getOrderById(orderId);
        if (order == null) return false;
        order.setStatus(status);
        return true;
    }
}
