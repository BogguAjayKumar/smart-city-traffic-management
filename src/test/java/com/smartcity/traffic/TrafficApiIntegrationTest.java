package com.smartcity.traffic;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "smartcity.simulation.auto-tick-enabled=false")
@AutoConfigureMockMvc
class TrafficApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void resetState() throws Exception {
        mockMvc.perform(post("/api/v1/simulation/reset"))
                .andExpect(status().isOk());
    }

    @Test
    void dashboardRendersSuccessfully() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Smart-City Traffic Operations Center")));

        mockMvc.perform(get("/css/dashboard.css"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/js/dashboard.js"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/vendor/leaflet/leaflet.css"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/vendor/leaflet/leaflet.js"))
                .andExpect(status().isOk());
    }

    @Test
    void fullWorkflowRoutesIncidentsWeatherDensityEmergenciesAndTicks() throws Exception {
        // 1. Network snapshot (45 Hyderabad junctions, 166 directional segments)
        mockMvc.perform(get("/api/v1/network"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalIntersections").value(45))
                .andExpect(jsonPath("$.kpis.totalRoadSegments").value(166));

        // 2. Update density & weather
        mockMvc.perform(put("/api/v1/density")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"zone": "IT_CORRIDOR", "trafficDensity": 0.92}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(1))));

        mockMvc.perform(put("/api/v1/weather")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weatherCondition": "HEAVY_RAIN"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(166)));

        // 3. Report an incident
        MvcResult incResult = mockMvc.perform(post("/api/v1/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "roadId": "R-KHB-PNJ-F",
                                  "type": "ACCIDENT",
                                  "severity": "HIGH",
                                  "blockedLanes": 3,
                                  "fullClosure": true,
                                  "durationTicks": 8
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("INC-001"))
                .andReturn();

        String incBody = incResult.getResponse().getContentAsString();
        assert incBody.contains("INC-001");

        mockMvc.perform(get("/api/v1/incidents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // 4. Recommend up to 8 diverse routes avoiding closed road + distribute city fleet
        mockMvc.perform(post("/api/v1/routes/recommend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originIntersectionId": "HYD-CHM",
                                  "destinationIntersectionId": "HYD-HTC",
                                  "vehicleClass": "CIVILIAN",
                                  "maxAlternatives": 8,
                                  "avoidHighways": false
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.routes", hasSize(greaterThanOrEqualTo(4))));

        mockMvc.perform(post("/api/v1/simulation/distribute"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalRoadSegments").value(166))
                .andExpect(jsonPath("$.kpis.routeUtilizationPercent").value(100.0));

        // 5. Dispatch emergency vehicle and complete it
        mockMvc.perform(post("/api/v1/emergencies/dispatch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "vehicleId": "108-AMB-204",
                                  "vehicleType": "AMBULANCE",
                                  "priority": "CRITICAL_LIFE_THREAT",
                                  "originIntersectionId": "HYD-CHM",
                                  "destinationIntersectionId": "HYD-JBL",
                                  "notes": "Apollo Jubilee trauma"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.dispatchId").value("EMG-001"))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(post("/api/v1/simulation/tick"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.simulationTick").value(1));

        mockMvc.perform(post("/api/v1/emergencies/EMG-001/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARRIVED"));

        mockMvc.perform(delete("/api/v1/incidents/INC-001"))
                .andExpect(status().isNoContent());
    }

    @Test
    void validationAndNotFoundErrorsReturnStructuredJson() throws Exception {
        mockMvc.perform(post("/api/v1/routes/recommend")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "originIntersectionId": "INVALID",
                                  "destinationIntersectionId": "HYD-PNJ",
                                  "vehicleClass": "CIVILIAN"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        mockMvc.perform(put("/api/v1/density")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roadId": "R-PNJ-AMP-F", "trafficDensity": 5.0}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.trafficDensity").exists());
    }
}
