package com.ecomflow.service;

import java.util.List;

import com.ecomflow.model.Address;
import com.ecomflow.model.Cart;
import com.ecomflow.model.Customer;
import com.ecomflow.model.Order;
import com.ecomflow.repository.OrderRepository;
import com.ecomflow.repository.UserRepository;

public class CustomerService {
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public CustomerService(OrderRepository orderRepository, UserRepository userRepository) {
        if (orderRepository == null || userRepository == null) {
            throw new IllegalArgumentException("Repositories for CustomerService cannot be null.");
        }
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    public List<Order> getOrderHistory(Customer customer) {
        if (customer == null) {
            return List.of();
        }
        return orderRepository.getOrdersByCustomer(customer.getUserId());
    }

    public Cart getCart(Customer customer) {
        if (customer == null) {
            return null;
        }
        return customer.getCart();
    }

    public void updateAddress(Customer customer, Address newAddress) {
        if (customer != null && newAddress != null) {
            updateProfile(customer, customer.getPhone(), newAddress);
        }
    }

    public void updateProfile(Customer customer, String phone, Address newAddress) {
        if (customer == null || newAddress == null) {
            throw new IllegalArgumentException("Customer and address are required to update a profile.");
        }
        String oldPhone = customer.getPhone();
        Address oldAddress = customer.getAddress();
        customer.setPhone(phone);
        customer.setAddress(newAddress);
        try {
            if (!userRepository.updateUser(customer)) {
                throw new IllegalStateException("Could not save the customer profile.");
            }
        } catch (RuntimeException e) {
            customer.setPhone(oldPhone);
            customer.setAddress(oldAddress);
            throw e;
        }
    }
}
