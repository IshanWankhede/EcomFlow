package com.ecomflow.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class DbInitializer {
    private DbInitializer() {
    }

    public static void init() {
        try (Connection connection = DBConnection.get()) {
            String schema = Files.readString(Path.of("sql", "schema.sql"));
            for (String sql : schema.split(";")) {
                String statementSql = sql.trim();
                if (!statementSql.isEmpty()) {
                    try (PreparedStatement statement = connection.prepareStatement(statementSql)) {
                        statement.execute();
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read sql/schema.sql.", e);
        } catch (SQLException e) {
            throw new com.ecomflow.exceptions.DataAccessException(
                    "Failed to initialize database schema: " + e.getMessage(), e);
        }
    }
}
