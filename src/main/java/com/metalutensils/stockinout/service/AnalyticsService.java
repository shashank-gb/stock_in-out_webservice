package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AgentDto;
import com.metalutensils.stockinout.entity.Product;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.TransactionItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsService {

    private final ProductRepository productRepository;
    private final TransactionItemRepository transactionItemRepository;

    @Transactional(readOnly = true)
    public AgentDto.ProfitAndLossReport getProfitAndLoss(String startDateStr, String endDateStr, String materialName) {
        OffsetDateTime start = parseDate(startDateStr, true);
        OffsetDateTime end = parseDate(endDateStr, false);
        String matFilter = (materialName != null && !materialName.isBlank() && !materialName.equalsIgnoreCase("all"))
                ? materialName.trim() : null;
        String normalizedMatFilter = matFilter != null ? matFilter.toLowerCase() : null;

        TransactionItemRepository.ProfitAndLossProjection salesAndProfit =
                transactionItemRepository.calculateSalesAndProfit(start, end, normalizedMatFilter);

        BigDecimal totalPurchases = transactionItemRepository.calculatePurchases(start, end, normalizedMatFilter);

        BigDecimal totalSales = salesAndProfit != null && salesAndProfit.getTotalSales() != null
                ? salesAndProfit.getTotalSales() : BigDecimal.ZERO;
        BigDecimal cogs = salesAndProfit != null && salesAndProfit.getTotalCogs() != null
                ? salesAndProfit.getTotalCogs() : BigDecimal.ZERO;
        BigDecimal grossProfit = salesAndProfit != null && salesAndProfit.getGrossProfit() != null
                ? salesAndProfit.getGrossProfit() : BigDecimal.ZERO;
        BigDecimal purchases = totalPurchases != null ? totalPurchases : BigDecimal.ZERO;

        return new AgentDto.ProfitAndLossReport(
                startDateStr,
                endDateStr,
                matFilter != null ? matFilter : "ALL",
                totalSales,
                purchases,
                cogs,
                grossProfit,
                "INR"
        );
    }

    @Transactional(readOnly = true)
    public List<AgentDto.LowStockProductDto> getLowStockAlerts() {
        List<Product> products = productRepository.findLowStockAlerts();
        return products.stream()
                .map(p -> new AgentDto.LowStockProductDto(
                        p.getId(),
                        p.getSku(),
                        p.getName(),
                        p.getMaterial() != null ? p.getMaterial().getName() : "N/A",
                        p.getBrand() != null ? p.getBrand().getName() : "N/A",
                        p.getCurrentStock(),
                        p.getMinStockAlert(),
                        p.getUnitType(),
                        p.getMinStockAlert().subtract(p.getCurrentStock()).max(BigDecimal.ZERO)
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AgentDto.MaterialValuationDto> getStockValuationByMaterial() {
        List<ProductRepository.MaterialValuationProjection> projections = productRepository.getStockValuationByMaterial();
        return projections.stream()
                .map(proj -> {
                    BigDecimal cost = proj.getTotalCostValue() != null ? proj.getTotalCostValue() : BigDecimal.ZERO;
                    BigDecimal retail = proj.getTotalRetailValue() != null ? proj.getTotalRetailValue() : BigDecimal.ZERO;
                    BigDecimal profit = retail.subtract(cost);
                    return new AgentDto.MaterialValuationDto(
                            proj.getMaterialName(),
                            proj.getProductCount(),
                            proj.getTotalQuantity(),
                            cost,
                            retail,
                            profit
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AgentDto.TopSellingProductDto> getTopSellingProducts(String startDateStr, String endDateStr, int limit) {
        OffsetDateTime start = parseDate(startDateStr, true);
        OffsetDateTime end = parseDate(endDateStr, false);
        int fetchLimit = limit > 0 ? limit : 10;

        List<TransactionItemRepository.TopSellingProductProjection> projections =
                transactionItemRepository.findTopSellingProducts(start, end, PageRequest.of(0, fetchLimit));

        return projections.stream()
                .map(p -> new AgentDto.TopSellingProductDto(
                        p.getProductId(),
                        p.getProductSku(),
                        p.getProductName(),
                        p.getUnitType(),
                        p.getTotalQuantity(),
                        p.getTotalRevenue(),
                        p.getTotalProfit()
                ))
                .toList();
    }

    private OffsetDateTime parseDate(String dateStr, boolean isStart) {
        if (dateStr == null || dateStr.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(dateStr);
        } catch (DateTimeParseException e1) {
            try {
                LocalDate localDate = LocalDate.parse(dateStr);
                return isStart ? localDate.atStartOfDay().atOffset(ZoneOffset.UTC)
                               : localDate.atTime(23, 59, 59, 999999999).atOffset(ZoneOffset.UTC);
            } catch (DateTimeParseException e2) {
                log.warn("Unable to parse date string: {}, ignoring", dateStr);
                return null;
            }
        }
    }
}
