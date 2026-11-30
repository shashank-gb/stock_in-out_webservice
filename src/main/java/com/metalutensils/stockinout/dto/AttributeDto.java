package com.metalutensils.stockinout.dto;

import java.time.OffsetDateTime;
import java.util.List;

public class AttributeDto {

    public record MaterialDto(
            Long id,
            String name,
            String code,
            OffsetDateTime createdAt
    ) {}

    public record BrandDto(
            Long id,
            String name,
            String code,
            OffsetDateTime createdAt
    ) {}

    public record AttributesResponseDto(
            List<MaterialDto> materials,
            List<BrandDto> brands
    ) {}
}
