package com.ecomflow.model;

import com.ecomflow.security.PasswordUtil;

public abstract class User {
    private int userId;
    private String name;
    private String email;
    private String password;
    private String phone;

    public User(String name, String email, String password, String phone) {
        this(0, name, email, password, phone);
    }

    protected User(int userId, String name, String email, String password, String phone) {
        this.userId = userId;
        setName(name);
        setEmail(email);
        setPassword(password);
        setPhone(phone);
    }

    public boolean login(String enteredEmail, String enteredPassword) {
        if (enteredEmail != null && enteredPassword != null
                && this.email.equalsIgnoreCase(enteredEmail.trim())
                && PasswordUtil.verify(enteredPassword, this.password)) {
            System.out.println("User " + name + " (" + email + ") logged in successfully.");
            return true;
        }
        System.out.println("Login failed for " + enteredEmail);
        return false;
    }

    public void logout() {
        System.out.println("User " + name + " (" + email + ") logged out.");
    }

    /**
     * Protected helper — returns a compact identity string for use by subclass
     * displayProfile() implementations. Demonstrates the {@code protected} access
     * modifier: accessible within this class, its subclasses (Customer, Admin),
     * and the same package, but NOT from unrelated external classes.
     */
    protected String getProfileSummary() {
        return String.format("ID: %d | %s <%s>", userId, name, email);
    }

    public void displayProfile() {
        System.out.println("----------------------------------------");
        System.out.println("User ID  : " + userId);
        System.out.println("Name     : " + name);
        System.out.println("Email    : " + email);
        System.out.println("Phone    : " + phone);
        System.out.println("----------------------------------------");
    }

    public int getUserId() {
        return userId;
    }

    // Repository-assigned identity keeps persistence IDs out of constructors used by services.
    public final void assignUserIdFromRepository(int userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("User ID must be positive.");
        }
        this.userId = userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Name cannot be empty.");
        }
        this.name = name.trim();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email cannot be empty.");
        }
        this.email = email.trim();
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        if (password == null || password.trim().isEmpty()) {
            throw new IllegalArgumentException("Password cannot be empty.");
        }
        this.password = PasswordUtil.isHashFormat(password) ? password : PasswordUtil.hash(password);
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = (phone != null) ? phone.trim() : "";
    }

}
