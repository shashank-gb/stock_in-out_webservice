package com.metalutensils.stockinout.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AskRequest(
        @NotBlank(message = "Question cannot be empty")
        @Size(max = 500, message = "Question must not exceed 500 characters")
        String question
) {}
