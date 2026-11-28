package com.ecomflow.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import com.ecomflow.exceptions.DataAccessException;

public final class DbInitializer {
    private DbInitializer() {
    }

    public static void init() {
        try (Connection connection = DBConnection.get()) {
            System.out.println("DB connected");

            String schema = Files.readString(Path.of("sql", "schema.sql"));
            for (String sql : schema.split(";")) {
                String statementSql = sql.trim();
                if (!statementSql.isEmpty()) {
                    try (PreparedStatement statement = connection.prepareStatement(statementSql)) {
                        statement.execute();
                    }
                }
            }
        } catch (DataAccessException e) {
            System.err.println("Database connection failed: " + e.getMessage());
            throw e;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read sql/schema.sql.", e);
        } catch (SQLException e) {
            DataAccessException failure = new DataAccessException(
                    "Failed to initialize database schema: " + e.getMessage(), e);
            System.err.println(failure.getMessage());
            throw failure;
        }
    }
}
