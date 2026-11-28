package com.ecomflow.exceptions;

import java.sql.SQLException;

// Unchecked so repository failures do not expose JDBC details in service APIs.
public class DataAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public DataAccessException(String message, SQLException cause) {
        super(message, cause);
    }
}
