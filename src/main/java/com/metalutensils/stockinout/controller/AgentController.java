package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.agent.StoreAnalyticsTools;
import com.metalutensils.stockinout.dto.AgentDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@Slf4j
@RestController
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentController {

    private final ChatClient chatClient;
    private final StoreAnalyticsTools storeAnalyticsTools;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chat(@Valid @RequestBody AgentDto.ChatRequest request) {
        log.info("Agent chat stream initiated for prompt: {}", request.message());
        return chatClient.prompt()
                .user(request.message())
                .tools(storeAnalyticsTools)
                .stream()
                .content()
                .onErrorResume(ex -> {
                    log.error("Error during streaming chat response: ", ex);
                    return Flux.just("Error generating response: " + ex.getMessage());
                });
    }
}
