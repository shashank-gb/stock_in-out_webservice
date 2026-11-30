package com.metalutensils.stockinout.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class HealthController {
    @GetMapping("/")
    public Map<String, String> home() {
        return Map.of(
                "application", "stock-in-out",
                "status", "UP",
                "message", "Spring Boot application is running"
        );
    }
}
