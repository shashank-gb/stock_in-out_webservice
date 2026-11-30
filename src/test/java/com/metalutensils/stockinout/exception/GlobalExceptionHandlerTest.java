package com.metalutensils.stockinout.exception;

import com.metalutensils.stockinout.dto.ErrorResponseDto;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("Handles BusinessValidationException with HTTP 400 Bad Request")
    void shouldHandleBusinessValidationException() {
        BusinessValidationException ex = new BusinessValidationException("Insufficient stock for Deep Kadhai: available 4.500 KG");
        ResponseEntity<ErrorResponseDto> response = handler.handleBusinessValidationException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(400);
        assertThat(response.getBody().message()).isEqualTo("Insufficient stock for Deep Kadhai: available 4.500 KG");
    }

    @Test
    @DisplayName("Handles ObjectOptimisticLockingFailureException with HTTP 409 Conflict")
    void shouldHandleOptimisticLockingFailure() {
        ObjectOptimisticLockingFailureException ex =
                new ObjectOptimisticLockingFailureException("Product", "uuid-123");
        ResponseEntity<ErrorResponseDto> response = handler.handleOptimisticLockingFailure(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(409);
        assertThat(response.getBody().message()).isEqualTo("Stock was updated by another session, please retry");
    }

    @Test
    @DisplayName("Handles EntityNotFoundException with HTTP 404 Not Found")
    void shouldHandleEntityNotFoundException() {
        EntityNotFoundException ex = new EntityNotFoundException("Product not found with id: 123");
        ResponseEntity<ErrorResponseDto> response = handler.handleEntityNotFoundException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(404);
        assertThat(response.getBody().message()).isEqualTo("Product not found with id: 123");
    }

    @Test
    @DisplayName("Handles HttpRequestMethodNotSupportedException with HTTP 405 Method Not Allowed")
    void shouldHandleHttpRequestMethodNotSupportedException() {
        org.springframework.web.HttpRequestMethodNotSupportedException ex =
                new org.springframework.web.HttpRequestMethodNotSupportedException("POST");
        ResponseEntity<ErrorResponseDto> response = handler.handleMethodNotSupported(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(405);
        assertThat(response.getBody().message()).contains("Request method 'POST' is not supported");
    }
}
