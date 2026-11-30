package com.metalutensils.stockinout.dto;

import java.time.OffsetDateTime;

public record ErrorResponseDto(
        OffsetDateTime timestamp,
        int status,
        String message
) {
    public ErrorResponseDto(int status, String message) {
        this(OffsetDateTime.now(), status, message);
    }
}
