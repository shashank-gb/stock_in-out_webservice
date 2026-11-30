package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AttributeDto;
import com.metalutensils.stockinout.repository.BrandRepository;
import com.metalutensils.stockinout.repository.MaterialRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AttributeService {

    private final MaterialRepository materialRepository;
    private final BrandRepository brandRepository;

    @Transactional(readOnly = true)
    public AttributeDto.AttributesResponseDto getAttributes() {
        List<AttributeDto.MaterialDto> materials = materialRepository.findAll(Sort.by("name")).stream()
                .map(m -> new AttributeDto.MaterialDto(m.getId(), m.getName(), m.getCode(), m.getCreatedAt()))
                .toList();

        List<AttributeDto.BrandDto> brands = brandRepository.findAll(Sort.by("name")).stream()
                .map(b -> new AttributeDto.BrandDto(b.getId(), b.getName(), b.getCode(), b.getCreatedAt()))
                .toList();

        return new AttributeDto.AttributesResponseDto(materials, brands);
    }
}
