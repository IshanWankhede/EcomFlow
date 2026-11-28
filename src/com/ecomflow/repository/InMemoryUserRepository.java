package com.ecomflow.repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.ecomflow.model.User;

public class InMemoryUserRepository implements UserRepository {
    private final Map<String, User> usersByEmail = new HashMap<>();
    private final Set<String> usedEmails = new HashSet<>();
    private int nextUserId = 1001;

    @Override
    public boolean addUser(User user) {
        if (user == null || user.getEmail() == null) {
            return false;
        }
        if (user.getUserId() <= 0) {
            user.assignUserIdFromRepository(nextUserId++);
        } else {
            nextUserId = Math.max(nextUserId, user.getUserId() + 1);
        }
        String key = user.getEmail().toLowerCase().trim();
        usersByEmail.put(key, user);
        usedEmails.add(key);
        return true;
    }

    @Override
    public boolean updateUser(User user) {
        if (user == null || user.getEmail() == null) {
            return false;
        }
        String newKey = user.getEmail().toLowerCase().trim();
        String oldKey = null;
        for (Map.Entry<String, User> entry : usersByEmail.entrySet()) {
            if (entry.getValue().getUserId() == user.getUserId()) {
                oldKey = entry.getKey();
                break;
            }
        }
        if (oldKey == null || (!oldKey.equals(newKey) && usersByEmail.containsKey(newKey))) {
            return false;
        }
        usersByEmail.remove(oldKey);
        usedEmails.remove(oldKey);
        usersByEmail.put(newKey, user);
        usedEmails.add(newKey);
        return true;
    }

    @Override
    public User getUserById(int userId) {
        for (User user : usersByEmail.values()) {
            if (user.getUserId() == userId) {
                return user;
            }
        }
        return null;
    }

    @Override
    public User getUserByEmail(String email) {
        if (email == null) return null;
        return usersByEmail.get(email.toLowerCase().trim());
    }

    @Override
    public boolean isEmailTaken(String email) {
        if (email == null) return false;
        return usedEmails.contains(email.toLowerCase().trim());
    }

    @Override
    public boolean removeUser(String email) {
        if (email == null) return false;
        String key = email.toLowerCase().trim();
        usedEmails.remove(key);
        return usersByEmail.remove(key) != null;
    }

    @Override
    public List<User> getAllUsers() {
        return new ArrayList<>(usersByEmail.values());
    }
}
