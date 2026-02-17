package com.dboptimizer.controller;

import com.dboptimizer.dto.ApiDtos.AnalyzeQueryRequest;
import com.dboptimizer.model.ExecutionPlan.WorkloadType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@DisplayName("Analysis Controller Integration Tests")
class AnalysisControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("POST /api/v1/analysis/analyze - Should analyze query successfully")
    void shouldAnalyzeQuery() throws Exception {
        AnalyzeQueryRequest request = AnalyzeQueryRequest.builder()
            .sqlText("SELECT o.*, c.name FROM orders o JOIN customers c ON o.customer_id = c.id WHERE o.status = 'PENDING' ORDER BY o.created_date DESC")
            .workloadType(WorkloadType.OLTP)
            .includeRecommendations(true)
            .build();

        mockMvc.perform(post("/api/v1/analysis/analyze")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.plan").exists())
            .andExpect(jsonPath("$.plan.sqlHash").isNotEmpty())
            .andExpect(jsonPath("$.plan.totalCost").isNumber())
            .andExpect(jsonPath("$.summary").exists())
            .andExpect(jsonPath("$.summary.overallHealthScore").isNotEmpty());
    }

    @Test
    @DisplayName("POST /api/v1/analysis/analyze - Should reject empty SQL")
    void shouldRejectEmptySql() throws Exception {
        AnalyzeQueryRequest request = AnalyzeQueryRequest.builder()
            .sqlText("")
            .build();

        mockMvc.perform(post("/api/v1/analysis/analyze")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/v1/analysis/recommendations - Should return recommendations")
    void shouldReturnRecommendations() throws Exception {
        mockMvc.perform(get("/api/v1/analysis/recommendations")
                .param("minConfidence", "0.5"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("GET /api/v1/dashboard/stats - Should return dashboard stats")
    void shouldReturnDashboardStats() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/stats"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalQueriesAnalyzed").isNumber());
    }

    @Test
    @DisplayName("GET /api/v1/dashboard/health - Should return health status")
    void shouldReturnHealth() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }
}
