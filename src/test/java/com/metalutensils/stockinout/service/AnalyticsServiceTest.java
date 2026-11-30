package com.metalutensils.stockinout.service;

import com.metalutensils.stockinout.dto.AgentDto;
import com.metalutensils.stockinout.entity.Material;
import com.metalutensils.stockinout.entity.Product;
import com.metalutensils.stockinout.entity.UnitType;
import com.metalutensils.stockinout.repository.ProductRepository;
import com.metalutensils.stockinout.repository.TransactionItemRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private TransactionItemRepository transactionItemRepository;

    @InjectMocks
    private AnalyticsService analyticsService;

    @Test
    @DisplayName("P&L: Returns accurate profit and loss figures in INR")
    void shouldReturnAccurateProfitAndLossReport() {
        TransactionItemRepository.ProfitAndLossProjection pnlMock = new TransactionItemRepository.ProfitAndLossProjection() {
            @Override
            public BigDecimal getTotalSales() {
                return new BigDecimal("50000.00");
            }

            @Override
            public BigDecimal getTotalCogs() {
                return new BigDecimal("35000.00");
            }

            @Override
            public BigDecimal getGrossProfit() {
                return new BigDecimal("15000.00");
            }
        };

        when(transactionItemRepository.calculateSalesAndProfit(any(), any(), any())).thenReturn(pnlMock);
        when(transactionItemRepository.calculatePurchases(any(), any(), any())).thenReturn(new BigDecimal("40000.00"));

        AgentDto.ProfitAndLossReport report = analyticsService.getProfitAndLoss("2026-01-01", "2026-01-31", "Brass");

        assertThat(report.totalSales()).isEqualByComparingTo("50000.00");
        assertThat(report.costOfGoodsSold()).isEqualByComparingTo("35000.00");
        assertThat(report.grossProfit()).isEqualByComparingTo("15000.00");
        assertThat(report.totalPurchases()).isEqualByComparingTo("40000.00");
        assertThat(report.currency()).isEqualTo("INR");

        // Verify lowercase normalized filter is passed to the database query
        verify(transactionItemRepository).calculateSalesAndProfit(any(), any(), eq("brass"));
        verify(transactionItemRepository).calculatePurchases(any(), any(), eq("brass"));
    }

    @Test
    @DisplayName("P&L: Passes null material filter when materialName is null or 'all'")
    void shouldPassNullMaterialFilterWhenNullOrAll() {
        TransactionItemRepository.ProfitAndLossProjection pnlMock = new TransactionItemRepository.ProfitAndLossProjection() {
            @Override
            public BigDecimal getTotalSales() { return BigDecimal.ZERO; }
            @Override
            public BigDecimal getTotalCogs() { return BigDecimal.ZERO; }
            @Override
            public BigDecimal getGrossProfit() { return BigDecimal.ZERO; }
        };
        when(transactionItemRepository.calculateSalesAndProfit(any(), any(), isNull())).thenReturn(pnlMock);
        when(transactionItemRepository.calculatePurchases(any(), any(), isNull())).thenReturn(BigDecimal.ZERO);

        analyticsService.getProfitAndLoss(null, null, null);
        verify(transactionItemRepository).calculateSalesAndProfit(isNull(), isNull(), isNull());

        analyticsService.getProfitAndLoss(null, null, "ALL");
        verify(transactionItemRepository, times(2)).calculateSalesAndProfit(isNull(), isNull(), isNull());
    }

    @Test
    @DisplayName("Low Stock Alerts: Identifies products at or below threshold and computes deficit")
    void shouldReturnLowStockAlertsWithDeficit() {
        Product p1 = Product.builder()
                .id(UUID.randomUUID())
                .name("Brass Thali")
                .sku("BRS-THALI-01")
                .material(Material.builder().name("Brass").build())
                .currentStock(new BigDecimal("3.000"))
                .minStockAlert(new BigDecimal("10.000"))
                .unitType(UnitType.PCS)
                .build();

        when(productRepository.findLowStockAlerts()).thenReturn(List.of(p1));

        List<AgentDto.LowStockProductDto> alerts = analyticsService.getLowStockAlerts();

        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).name()).isEqualTo("Brass Thali");
        assertThat(alerts.get(0).deficit()).isEqualByComparingTo("7.000");
    }

    @Test
    @DisplayName("Stock Valuation: Groups valuation by material")
    void shouldReturnStockValuationGroupedByMaterial() {
        ProductRepository.MaterialValuationProjection proj = new ProductRepository.MaterialValuationProjection() {
            @Override
            public String getMaterialName() {
                return "Copper";
            }

            @Override
            public Long getProductCount() {
                return 5L;
            }

            @Override
            public BigDecimal getTotalQuantity() {
                return new BigDecimal("50.000");
            }

            @Override
            public BigDecimal getTotalCostValue() {
                return new BigDecimal("25000.00");
            }

            @Override
            public BigDecimal getTotalRetailValue() {
                return new BigDecimal("40000.00");
            }
        };

        when(productRepository.getStockValuationByMaterial()).thenReturn(List.of(proj));

        List<AgentDto.MaterialValuationDto> valuations = analyticsService.getStockValuationByMaterial();

        assertThat(valuations).hasSize(1);
        assertThat(valuations.get(0).materialName()).isEqualTo("Copper");
        assertThat(valuations.get(0).potentialProfit()).isEqualByComparingTo("15000.00");
    }
}
