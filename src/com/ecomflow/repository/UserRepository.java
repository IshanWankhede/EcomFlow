package com.ecomflow.repository;

import java.sql.Connection;
import java.util.List;

import com.ecomflow.model.User;

public interface UserRepository {
    boolean addUser(User user);

    boolean updateUser(User user);

    default boolean updateUser(User user, Connection connection) {
        return updateUser(user);
    }

    User getUserById(int userId);

    default User getUserById(int userId, Connection connection) {
        return getUserById(userId);
    }

    default User getUserByIdForOrder(int userId, Connection connection) {
        return getUserById(userId, connection);
    }

    User getUserByEmail(String email);

    boolean isEmailTaken(String email);

    boolean removeUser(String email);

    List<User> getAllUsers();
}
