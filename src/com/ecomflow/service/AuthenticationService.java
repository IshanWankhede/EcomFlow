package com.ecomflow.service;

import com.ecomflow.exceptions.InvalidLoginException;
import com.ecomflow.model.Address;
import com.ecomflow.model.Admin;
import com.ecomflow.model.Customer;
import com.ecomflow.model.User;
import com.ecomflow.repository.UserRepository;
import com.ecomflow.security.PasswordUtil;

public class AuthenticationService {
    private final UserRepository userRepository;
    private User currentUser;

    public AuthenticationService(UserRepository userRepository) {
        if (userRepository == null) {
            throw new IllegalArgumentException("UserRepository cannot be null.");
        }
        this.userRepository = userRepository;
    }

    public Customer registerCustomer(String name, String email, String password, String phone, Address address) {
        validateCredentials(name, email, password);
        Customer customer = new Customer(name, email, PasswordUtil.hash(password), phone, address);
        userRepository.addUser(customer);
        return customer;
    }

    public Admin registerAdmin(String name, String email, String password, String phone) {
        validateCredentials(name, email, password);
        Admin admin = new Admin(name, email, PasswordUtil.hash(password), phone);
        userRepository.addUser(admin);
        return admin;
    }

    public User login(String email, String password) throws InvalidLoginException {
        if (email == null || email.trim().isEmpty() || password == null || password.trim().isEmpty()) {
            throw new InvalidLoginException("Login failed: Email and password must not be empty.");
        }

        User user = userRepository.getUserByEmail(email.trim());
        if (user == null || !PasswordUtil.verify(password, user.getPassword())) {
            throw new InvalidLoginException("Login failed: Invalid email or password for " + email);
        }

        this.currentUser = user;
        return user;
    }

    public void logout() {
        if (currentUser != null) {
            currentUser.logout();
            currentUser = null;
        }
    }

    public void logout(User user) {
        if (user != null) {
            user.logout();
            if (currentUser != null && currentUser.getUserId() == user.getUserId()) {
                currentUser = null;
            }
        }
    }

    public User getCurrentUser() {
        return currentUser;
    }

    private void validateCredentials(String name, String email, String password) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Registration failed: Name cannot be empty.");
        }
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Registration failed: Email cannot be empty.");
        }
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("Registration failed: Password cannot be empty.");
        }
        if (userRepository.isEmailTaken(email.trim())) {
            throw new IllegalArgumentException("Registration failed: Email '" + email + "' is already registered.");
        }
    }
}
