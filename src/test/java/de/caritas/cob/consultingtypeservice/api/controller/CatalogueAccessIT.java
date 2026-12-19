package de.caritas.cob.consultingtypeservice.api.controller;

import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.COOKIE;
import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.HEADER;
import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.VALUE;
import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.topicCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.caritas.cob.consultingtypeservice.api.auth.UserRole;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Exercise the real chain, including trailing-slash handling and method security. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "server.address=127.0.0.1")
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.profiles.active=testing")
class CatalogueAccessIT {

  @Autowired private MockMvc mvc;
  @LocalServerPort private int port;
  @MockitoBean private JwtDecoder jwtDecoder;

  private static Authentication platformAdmin() {
    return new AuthenticationMockBuilder()
        .withUserRole(UserRole.TENANT_ADMIN.getValue())
        .withTenantId("0")
        .build();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/consultingtypes/basic",
        "/consultingtypes/1/basic",
        "/consultingtypes/1/extended",
        "/consultingtypes/1/full",
        "/consultingtypes/byslug/consultingtype1/full",
        "/consultingtypes/groups",
        "/consultingtypeadmin",
        "/settings",
        "/topic-groups",
        "/topic/public/",
        "/topic/public/icons/cat-01.png",
        "/actuator/health/liveness",
        "/actuator/health/readiness",
        "/actuator/info"
      })
  void existingPublicReadsRemainAvailable(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isOk());
  }

  @Test
  void publicReadKeepsHeadSupportAndTheMissingTenantResponse() throws Exception {
    mvc.perform(head("/consultingtypes/1/full")).andExpect(status().isOk());
    mvc.perform(get("/consultingtypes/bytenant/987654/full"))
        .andExpect(status().isNoContent())
        .andExpect(content().bytes(new byte[0]));
    mvc.perform(get("/consultingtypes/bytenant/-1/full")).andExpect(status().isNoContent());
  }

  @Test
  void authenticatedTopicReadsKeepHeadAndTheHistoricalDefaultOperation() throws Exception {
    mvc.perform(head("/topic").with(authentication(platformAdmin()))).andExpect(status().isOk());
    mvc.perform(get("/topic/1").with(authentication(platformAdmin())))
        .andExpect(status().isNotImplemented());
  }

  @Test
  void legacyPublicHalListOnlyReturnsThePublicExtendedRepresentations() throws Exception {
    var mapper = new ObjectMapper();
    var response =
        mvc.perform(get("/consultingtypeadmin/consultingtypes?page=1&perPage=1000"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(5))
            .andReturn();
    var items = mapper.readTree(response.getResponse().getContentAsByteArray()).get("_embedded");
    assertThat(items.size()).isEqualTo(5);
    for (JsonNode item : items) {
      var extended =
          mvc.perform(get("/consultingtypes/{id}/extended", item.get("id").asInt()))
              .andExpect(status().isOk())
              .andReturn();
      assertThat(item).isEqualTo(mapper.readTree(extended.getResponse().getContentAsByteArray()));
    }
  }

  @Test
  void pageSizesAboveTheContractMaximumAreRejected() throws Exception {
    mvc.perform(get("/consultingtypeadmin/consultingtypes?page=1&perPage=1001"))
        .andExpect(status().isBadRequest());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/unassigned",
        "/error",
        "/settings/new",
        "/settingsadmin/new",
        "/consultingtypes/new",
        "/consultingtypeadmin/new",
        "/topic/public/new",
        "/topic/next",
        "/topicadmin/next",
        "/topic/batch/new",
        "/actuator/env",
        "/actuator/beans",
        "/version"
      })
  void unassignedRoutesDenyAnonymousAndPrivilegedRequests(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).with(authentication(platformAdmin()))).andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @CsvSource({
    "DELETE,/consultingtypes/1",
    "POST,/topic/public",
    "PATCH,/settings",
    "PUT,/topic",
    "POST,/topicadmin/catalogue",
    "DELETE,/settingsadmin",
    "GET,/settingsadmin"
  })
  void unassignedMethodsAreDeniedEvenWithCsrfAndPlatformAdmin(String method, String path)
      throws Exception {
    mvc.perform(
            request(HttpMethod.valueOf(method), path)
                .with(authentication(platformAdmin()))
                .with(topicCsrf()))
        .andExpect(status().isForbidden());
  }

  @ParameterizedTest
  @CsvSource({"GET,false,401", "POST,false,401", "GET,true,403", "POST,true,403"})
  void logoutDoesNotBypassTheDenyRuleOrRedirectApiClients(
      String method, boolean authenticated, int expectedStatus) throws Exception {
    var request =
        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/logout"))
            .timeout(Duration.ofSeconds(30))
            .method(method, HttpRequest.BodyPublishers.noBody())
            .header(HEADER, VALUE)
            .header("Cookie", COOKIE + "=" + VALUE);
    if (authenticated) {
      var token = ((JwtAuthenticationToken) platformAdmin()).getToken();
      when(jwtDecoder.decode(token.getTokenValue())).thenReturn(token);
      request.header("Authorization", "Bearer " + token.getTokenValue());
    }
    try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()) {
      var response = client.send(request.build(), HttpResponse.BodyHandlers.discarding());
      assertThat(response.statusCode()).isEqualTo(expectedStatus);
      assertThat(response.headers().firstValue("Location")).isEmpty();
    }
  }

  @Test
  void anonymousWritesAreStoppedBeforeRequestDeserialization() throws Exception {
    mvc.perform(post("/consultingtypes").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isUnauthorized());
    mvc.perform(patch("/consultingtypes/1").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isUnauthorized());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/topic",
        "/topic/1",
        "/topicadmin",
        "/topicadmin/1",
        "/topicadmin/catalogue",
        "/settingsadmin/smtp-sync-status",
        "/settingsadmin/smtp-credentials"
      })
  void privateReadsRequireAuthentication(String path) throws Exception {
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
  }

  @Test
  void invalidRolesDoNotGainWriteAccess() throws Exception {
    var caller =
        new AuthenticationMockBuilder().withUserRole("consultant").withTenantId("1").build();
    mvc.perform(
            patch("/consultingtypes/1")
                .with(authentication(caller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(get("/topicadmin/catalogue").with(authentication(caller)))
        .andExpect(status().isForbidden());
  }

  @Test
  void singleDomainUsesOneSharedCatalogueButResolvesTheForwardedLanguagePerRequest()
      throws Exception {
    for (String language : List.of("de", "en", "de")) {
      mvc.perform(
              get("/topic")
                  .header("tenantId", language.equals("de") ? "11" : "22")
                  .header("Accept-Language", language)
                  .with(authentication(platformAdmin())))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$[?(@.id == 1)].name").value(language + " an active topic"))
          .andExpect(jsonPath("$[?(@.id == 2)].status").value("INACTIVE"))
          .andExpect(jsonPath("$[?(@.id == 3)].name").value("de another topic"));
    }
  }

  @Test
  void singleDomainCannotUseACallerSuppliedZeroToEnterTheBulkRoute() throws Exception {
    mvc.perform(
            get("/topic/batch/tenants?tenantIds=1,2")
                .header("tenantId", "0")
                .with(authentication(platformAdmin())))
        .andExpect(status().isForbidden());
  }
}
