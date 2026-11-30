package com.metalutensils.stockinout.controller;

import com.metalutensils.stockinout.dto.AttributeDto;
import com.metalutensils.stockinout.service.AttributeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AttributeController.class)
class AttributeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AttributeService attributeService;

    @Test
    @DisplayName("GET /api/v1/attributes returns materials and brands")
    void shouldReturnAttributes() throws Exception {
        AttributeDto.MaterialDto mat = new AttributeDto.MaterialDto(1L, "Stainless Steel", "SS", OffsetDateTime.now());
        AttributeDto.BrandDto brand = new AttributeDto.BrandDto(1L, "Prestige", "PRE", OffsetDateTime.now());
        AttributeDto.AttributesResponseDto response = new AttributeDto.AttributesResponseDto(List.of(mat), List.of(brand));

        when(attributeService.getAttributes()).thenReturn(response);

        mockMvc.perform(get("/api/v1/attributes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.materials[0].name").value("Stainless Steel"))
                .andExpect(jsonPath("$.brands[0].name").value("Prestige"));
    }
}
