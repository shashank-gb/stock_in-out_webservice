package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.dto.AiChatResponse;
import com.metalutensils.stockinout.dto.AskRequest;
import com.metalutensils.stockinout.service.AiAnalyticsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class AiAnalyticsController {

    private final AiAnalyticsService aiAnalyticsService;

    @PostMapping("/ask")
    public ResponseEntity<AiChatResponse> ask(@Valid @RequestBody AskRequest request) {
        return ResponseEntity.ok(aiAnalyticsService.ask(request.question()));
    }
}
