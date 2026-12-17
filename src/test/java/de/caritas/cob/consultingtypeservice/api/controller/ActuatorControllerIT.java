package de.caritas.cob.consultingtypeservice.api.controller;

import static javax.ws.rs.core.MediaType.APPLICATION_JSON;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.caritas.cob.consultingtypeservice.ConsultingTypeServiceApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(classes = ConsultingTypeServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@AutoConfigureMockMvc(addFilters = false)
class ActuatorControllerIT {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  // Check exposure separately from request authorization. CatalogueAccessIT tests the denial.
  @Autowired private MockMvc mvcWithoutFilters;

  @BeforeEach
  public void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void getHealtcheck_Should_returnHealtcheck() throws Exception {
    mockMvc
        .perform(get("/actuator/health").contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("status", is("UP")));
  }

  @Test
  void getActuatorEndpoints_Should_return404NotFoundIfEndpointsNotExposed() throws Exception {
    mvcWithoutFilters
        .perform(get("/actuator/env").contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());

    mvcWithoutFilters
        .perform(get("/actuator/beans").contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  @Test
  void getVersion_Should_return404NotFound() throws Exception {
    mvcWithoutFilters
        .perform(get("/version").contentType(APPLICATION_JSON))
        .andExpect(status().isNotFound());
  }

  @Test
  void getActuatorInfo_Should_return200WithBuildMetadata() throws Exception {
    mockMvc
        .perform(get("/actuator/info").contentType(APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("build").exists());
  }
}
