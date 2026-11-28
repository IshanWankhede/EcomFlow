package com.ecomflow.repository;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import com.ecomflow.exceptions.DataAccessException;

public final class DBConnection {
    private static final String DEFAULT_URL = "jdbc:postgresql://localhost:5432/ecomflow";
    private static final String DEFAULT_USER = "postgres";

    private DBConnection() {
    }

    public static Connection get() {
        String url = environmentOrDefault("DB_URL", DEFAULT_URL);
        String user = environmentOrDefault("DB_USER", DEFAULT_USER);
        String password = System.getenv("DB_PASS");
        if (password == null) {
            password = "";
        }

        try {
            return DriverManager.getConnection(url, user, password);
        } catch (SQLException e) {
            throw new DataAccessException("Could not connect to PostgreSQL: " + e.getMessage(), e);
        }
    }

    private static String environmentOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
