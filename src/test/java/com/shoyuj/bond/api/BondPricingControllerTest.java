package com.shoyuj.bond.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shoyuj.bond.pricing.BondSpec;
import com.shoyuj.bond.schedule.Frequency;
import com.shoyuj.bond.schedule.PrincipalType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BondPricingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthAndPricingAndBatchAndYieldEndpoints() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.maxBatchSize").value(BatchPriceRequest.MAX_BATCH_SIZE));

        String pricePayload = """
                {
                  "issueDate": "2024-01-15",
                  "maturityDate": "2029-01-15",
                  "settlementDate": "2024-04-15",
                  "faceValue": 100.0,
                  "couponRate": 0.06,
                  "yield": 0.07,
                  "frequency": "SEMI_ANNUAL",
                  "dayCount": "ACT/ACT_ICMA"
                }
                """;

        mockMvc.perform(post("/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(pricePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cleanPrice").value(org.hamcrest.Matchers.closeTo(96.00450262, 1e-6)))
                .andExpect(jsonPath("$.accruedInterest").value(org.hamcrest.Matchers.closeTo(1.5, 1e-6)))
                .andExpect(jsonPath("$.priceElasticityToYield").isNumber());

        String batchPayload = """
                {
                  "bonds": [
                    %s,
                    {
                      "issueDate": "2024-01-15",
                      "maturityDate": "2034-01-15",
                      "settlementDate": "2024-07-15",
                      "faceValue": 100.0,
                      "couponRate": 0.065,
                      "yield": 0.065,
                      "frequency": "SEMI_ANNUAL",
                      "dayCount": "30/360_US"
                    }
                  ]
                }
                """.formatted(pricePayload);

        mockMvc.perform(post("/price/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.succeeded").value(2))
                .andExpect(jsonPath("$.failed").value(0))
                .andExpect(jsonPath("$.results[1].success").value(true))
                .andExpect(jsonPath("$.results[1].valuation.cleanPrice").value(org.hamcrest.Matchers.closeTo(100.0, 1e-9)));

        String yieldPayload = """
                {
                  "issueDate": "2024-01-15",
                  "maturityDate": "2029-01-15",
                  "settlementDate": "2024-04-15",
                  "faceValue": 100.0,
                  "couponRate": 0.06,
                  "targetPrice": 96.0045026241,
                  "frequency": "SEMI_ANNUAL",
                  "dayCount": "ACT/ACT_ICMA"
                }
                """;

        var yieldResult = mockMvc.perform(post("/yield")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(yieldPayload))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode node = objectMapper.readTree(yieldResult.getResponse().getContentAsString());
        assertThat(node.get("yieldToMaturity").asDouble())
                .isCloseTo(0.07, org.assertj.core.api.Assertions.within(1e-8));
    }

    @Test
    void batchReportsPerItemFailuresWithoutAbortingValidBondsAndEnforcesSizeCap() throws Exception {
        String partialBatchPayload = """
                {
                  "bonds": [
                    {
                      "issueDate": "2024-01-15",
                      "maturityDate": "2029-01-15",
                      "settlementDate": "2024-04-15",
                      "faceValue": 100.0,
                      "couponRate": 0.06,
                      "yield": 0.07,
                      "frequency": "SEMI_ANNUAL",
                      "dayCount": "ACT/ACT_ICMA"
                    },
                    {
                      "issueDate": "2024-01-15",
                      "maturityDate": "2029-01-15",
                      "settlementDate": "2030-01-15",
                      "faceValue": 100.0,
                      "couponRate": 0.06,
                      "yield": 0.07,
                      "frequency": "SEMI_ANNUAL",
                      "dayCount": "ACT/ACT_ICMA"
                    }
                  ]
                }
                """;

        mockMvc.perform(post("/price/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(partialBatchPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.succeeded").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[0].index").value(0))
                .andExpect(jsonPath("$.results[0].success").value(true))
                .andExpect(jsonPath("$.results[1].index").value(1))
                .andExpect(jsonPath("$.results[1].success").value(false))
                .andExpect(jsonPath("$.results[1].error").isNotEmpty());

        // Enforce MAX_BATCH_SIZE cap (10,001 items -> 400)
        String itemJson = """
                {"issueDate":"2024-01-15","maturityDate":"2029-01-15","settlementDate":"2024-04-15","faceValue":100.0,"couponRate":0.06,"yield":0.07,"frequency":"SEMI_ANNUAL","dayCount":"ACT/ACT_ICMA"}
                """.trim();
        StringBuilder oversized = new StringBuilder("{\"bonds\":[");
        for (int i = 0; i <= BatchPriceRequest.MAX_BATCH_SIZE; i++) {
            if (i > 0) {
                oversized.append(',');
            }
            oversized.append(itemJson);
        }
        oversized.append("]}");

        mockMvc.perform(post("/price/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(oversized.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void returns400OnInvalidInputsAndNoSolution() throws Exception {
        String invalidDates = """
                {
                  "issueDate": "2024-01-15",
                  "maturityDate": "2029-01-15",
                  "settlementDate": "2030-01-15",
                  "faceValue": 100.0,
                  "couponRate": 0.06,
                  "yield": 0.07,
                  "frequency": "SEMI_ANNUAL",
                  "dayCount": "ACT/ACT_ICMA"
                }
                """;

        mockMvc.perform(post("/price")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidDates))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        String impossibleYield = """
                {
                  "issueDate": "2024-01-15",
                  "maturityDate": "2029-01-15",
                  "settlementDate": "2024-04-15",
                  "faceValue": 100.0,
                  "couponRate": 0.06,
                  "targetPrice": 50000.0,
                  "frequency": "SEMI_ANNUAL",
                  "dayCount": "ACT/ACT_ICMA"
                }
                """;

        mockMvc.perform(post("/yield")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(impossibleYield))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void turkishLocaleDoesNotBreakEnumParsingInRequests() {
        Locale prev = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            PriceRequest priceReq = new PriceRequest(
                    LocalDate.of(2024, 1, 15),
                    LocalDate.of(2029, 1, 15),
                    LocalDate.of(2024, 4, 15),
                    100.0,
                    0.06,
                    0.07,
                    "semi_annual",
                    "act/act_icma",
                    "in",
                    "modified_following",
                    "bullet",
                    false
            );
            BondSpec spec = priceReq.toBondSpec();
            assertThat(spec.frequency()).isEqualTo(Frequency.SEMI_ANNUAL);
            assertThat(spec.principalType()).isEqualTo(PrincipalType.BULLET);

            YieldRequest yieldReq = new YieldRequest(
                    LocalDate.of(2024, 1, 15),
                    LocalDate.of(2029, 1, 15),
                    LocalDate.of(2024, 4, 15),
                    100.0,
                    0.06,
                    96.0,
                    false,
                    "semi_annual",
                    "act/act_icma",
                    "in",
                    "modified_following",
                    "bullet"
            );
            assertThat(yieldReq.toBondSpec().principalType()).isEqualTo(PrincipalType.BULLET);
        } finally {
            Locale.setDefault(prev);
        }
    }

    @Test
    void coreLibraryHasZeroSpringDependencies() throws Exception {
        List<String> corePackages = List.of("daycount", "calendar", "schedule", "pricing", "elasticity");
        Path mainRoot = Path.of("src/main/java/com/shoyuj/bond");
        for (String pkg : corePackages) {
            try (Stream<Path> files = Files.walk(mainRoot.resolve(pkg))) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String content = Files.readString(file);
                    assertThat(content)
                            .as("Core file %s must not import Spring", file)
                            .doesNotContain("org.springframework");
                }
            }
        }
    }
}
