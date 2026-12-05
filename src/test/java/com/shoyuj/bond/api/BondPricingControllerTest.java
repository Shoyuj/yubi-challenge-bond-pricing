package com.shoyuj.bond.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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

    @Test
    void healthAndPricingAndBatchAndYieldEndpoints() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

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
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.results[1].cleanPrice").value(org.hamcrest.Matchers.closeTo(100.0, 1e-9)));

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
        String body = yieldResult.getResponse().getContentAsString();
        com.fasterxml.jackson.databind.JsonNode node =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        assertThat(node.get("yieldToMaturity").asDouble())
                .isCloseTo(0.07, org.assertj.core.api.Assertions.within(1e-8));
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
