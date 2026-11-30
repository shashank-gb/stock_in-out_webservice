package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.dto.AttributeDto;
import com.metalutensils.stockinout.service.AttributeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attributes")
@RequiredArgsConstructor
public class AttributeController {

    private final AttributeService attributeService;

    @GetMapping
    public ResponseEntity<AttributeDto.AttributesResponseDto> getAttributes() {
        return ResponseEntity.ok(attributeService.getAttributes());
    }
}
