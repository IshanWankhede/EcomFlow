package com.ecomflow.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import com.ecomflow.exceptions.DataAccessException;
import com.ecomflow.model.Address;
import com.ecomflow.model.Admin;
import com.ecomflow.model.Customer;
import com.ecomflow.model.User;
import com.ecomflow.security.PasswordUtil;
import com.ecomflow.service.CartService;

public class JdbcUserRepository implements UserRepository {
    private static final String USER_COLUMNS =
            "user_id, role, name, email, password, phone, street, city, state, pincode, country";
    private final CartService cartService;

    public JdbcUserRepository() {
        this(new CartService());
    }

    public JdbcUserRepository(CartService cartService) {
        if (cartService == null) {
            throw new IllegalArgumentException("CartService cannot be null.");
        }
        this.cartService = cartService;
    }

    @Override
    public boolean addUser(User user) {
        if (user == null) return false;

        String sql = "INSERT INTO users (role, name, email, password, phone, street, city, state, pincode, country) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING user_id";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, roleFor(user));
            statement.setString(2, user.getName());
            statement.setString(3, user.getEmail());
            String storedPassword = user.getPassword();
            statement.setString(4, PasswordUtil.isHashFormat(storedPassword)
                    ? storedPassword
                    : PasswordUtil.hash(storedPassword));
            statement.setString(5, user.getPhone());
            bindAddress(statement, user, 6);

            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new SQLException("User insert returned no generated ID.");
                }
                user.assignUserIdFromRepository(result.getInt("user_id"));
                return true;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not add user: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateUser(User user) {
        try (Connection connection = DBConnection.get()) {
            return updateUser(user, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not update user: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean updateUser(User user, Connection connection) {
        if (user == null) return false;
        String sql = "UPDATE users SET name = ?, email = ?, password = ?, phone = ?, "
                + "street = ?, city = ?, state = ?, pincode = ?, country = ? WHERE user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, user.getName());
            statement.setString(2, user.getEmail());
            String storedPassword = user.getPassword();
            statement.setString(3, PasswordUtil.isHashFormat(storedPassword)
                    ? storedPassword
                    : PasswordUtil.hash(storedPassword));
            statement.setString(4, user.getPhone());
            bindAddress(statement, user, 5);
            statement.setInt(10, user.getUserId());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not update user: " + e.getMessage(), e);
        }
    }

    @Override
    public User getUserById(int userId) {
        try (Connection connection = DBConnection.get()) {
            return getUserById(userId, connection);
        } catch (SQLException e) {
            throw new DataAccessException("Could not get user: " + e.getMessage(), e);
        }
    }

    @Override
    public User getUserById(int userId, Connection connection) {
        return getUserById(userId, connection, true);
    }

    @Override
    public User getUserByIdForOrder(int userId, Connection connection) {
        return getUserById(userId, connection, false);
    }

    private User getUserById(int userId, Connection connection, boolean loadCart) {
        String sql = "SELECT " + USER_COLUMNS + " FROM users WHERE user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? mapRow(result, loadCart) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get user: " + e.getMessage(), e);
        }
    }

    @Override
    public User getUserByEmail(String email) {
        if (email == null) return null;
        String sql = "SELECT " + USER_COLUMNS + " FROM users WHERE LOWER(email) = LOWER(?)";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email.trim());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? mapRow(result) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not get user: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isEmailTaken(String email) {
        if (email == null) return false;
        String sql = "SELECT 1 FROM users WHERE LOWER(email) = LOWER(?)";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email.trim());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not check email: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean removeUser(String email) {
        if (email == null) return false;
        String sql = "DELETE FROM users WHERE LOWER(email) = LOWER(?)";
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email.trim());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("Could not remove user: " + e.getMessage(), e);
        }
    }

    @Override
    public List<User> getAllUsers() {
        String sql = "SELECT " + USER_COLUMNS + " FROM users ORDER BY user_id";
        List<User> users = new ArrayList<>();
        try (Connection connection = DBConnection.get();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                users.add(mapRow(result));
            }
            return users;
        } catch (SQLException e) {
            throw new DataAccessException("Could not get users: " + e.getMessage(), e);
        }
    }

    private static void bindAddress(PreparedStatement statement, User user, int firstIndex) throws SQLException {
        Address address = user instanceof Customer customer ? customer.getAddress() : null;
        if (address == null) {
            for (int index = firstIndex; index < firstIndex + 5; index++) {
                statement.setNull(index, Types.VARCHAR);
            }
            return;
        }
        statement.setString(firstIndex, address.getStreet());
        statement.setString(firstIndex + 1, address.getCity());
        statement.setString(firstIndex + 2, address.getState());
        statement.setString(firstIndex + 3, address.getPincode());
        statement.setString(firstIndex + 4, address.getCountry());
    }

    private static String roleFor(User user) {
        if (user instanceof Customer) return "CUSTOMER";
        if (user instanceof Admin) return "ADMIN";
        throw new IllegalArgumentException("Unsupported user subtype: " + user.getClass().getName());
    }

    private User mapRow(ResultSet result) throws SQLException {
        return mapRow(result, true);
    }

    private User mapRow(ResultSet result, boolean loadCart) throws SQLException {
        int userId = result.getInt("user_id");
        String role = result.getString("role");
        String name = result.getString("name");
        String email = result.getString("email");
        String password = result.getString("password");
        String phone = result.getString("phone");
        if (role == null) {
            throw new SQLException("User role is missing for user " + userId + ".");
        }

        User user = switch (role) {
            case "CUSTOMER" -> new Customer(
                    userId,
                    name,
                    email,
                    password,
                    phone,
                    new Address(
                            result.getString("street"),
                            result.getString("city"),
                            result.getString("state"),
                            result.getString("pincode"),
                            result.getString("country")));
            case "ADMIN" -> new Admin(userId, name, email, password, phone);
            default -> throw new SQLException("Unsupported user role in database: " + role);
        };
        if (loadCart && user instanceof Customer customer) {
            cartService.loadCart(customer);
        }
        return user;
    }
}
