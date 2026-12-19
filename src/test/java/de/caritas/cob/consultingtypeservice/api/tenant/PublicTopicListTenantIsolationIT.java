package de.caritas.cob.consultingtypeservice.api.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.caritas.cob.consultingtypeservice.ConsultingTypeServiceApplication;
import de.caritas.cob.consultingtypeservice.api.auth.UserRole;
import de.caritas.cob.consultingtypeservice.api.controller.AuthenticationMockBuilder;
import de.caritas.cob.consultingtypeservice.api.service.TenantService;
import de.caritas.cob.consultingtypeservice.tenantservice.generated.web.model.RestrictedTenantDTO;
import de.caritas.cob.consultingtypeservice.tenantservice.generated.web.model.Settings;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The public topic lists ({@code /topic}, {@code /topic/public}) answer with the topics of the
 * request's tenant only, including for a platform admin. Cross-tenant reads have their own
 * authorization checks on the admin catalogue and the agency search batch.
 */
@SpringBootTest(classes = ConsultingTypeServiceApplication.class)
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.profiles.active=testing")
@TestPropertySource(properties = "multitenancy.enabled=true")
@TestPropertySource(
    properties =
        "consulting.types.json.path=src/test/resources/consulting-type-settings-tenant-specific")
class PublicTopicListTenantIsolationIT {

  private static final long TENANT_1 = 1L;
  private static final long TENANT_2 = 2L;
  private static final long TOPIC_OF_TENANT_1 = 9311L;
  private static final long TOPIC_OF_TENANT_2 = 9321L;

  @Autowired private MockMvc mockMvc;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private EntityManagerFactory entityManagerFactory;

  @MockitoBean TenantService tenantService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @BeforeEach
  void seedOneTopicInTenantOneAndTwo() {
    var topicsEnabled =
        new RestrictedTenantDTO().settings(new Settings().featureTopicsEnabled(true));
    when(tenantService.getRestrictedTenantDataNoCache(anyLong())).thenReturn(topicsEnabled);
    when(tenantService.getRestrictedTenantDataBySubdomainNoCache(any())).thenReturn(topicsEnabled);
    insertTopic(TOPIC_OF_TENANT_1, TENANT_1);
    insertTopic(TOPIC_OF_TENANT_2, TENANT_2);
  }

  @AfterEach
  void removeSeededRows() {
    TenantContext.clear();
    jdbcTemplate.update(
        "DELETE FROM topic WHERE id IN (?, ?)", TOPIC_OF_TENANT_1, TOPIC_OF_TENANT_2);
  }

  private static Authentication platformAdmin() {
    return new AuthenticationMockBuilder()
        .withUserRole(UserRole.TENANT_ADMIN.getValue())
        .withTenantId("0")
        .build();
  }

  private static Authentication userOfTenant2() {
    return new AuthenticationMockBuilder()
        .withUserRole(UserRole.TOPIC_ADMIN.getValue())
        .withTenantId(String.valueOf(TENANT_2))
        .build();
  }

  private static MockHttpServletRequestBuilder inTenant(
      long tenantId, MockHttpServletRequestBuilder request) {
    return request.header("tenantId", String.valueOf(tenantId)).accept(MediaType.APPLICATION_JSON);
  }

  @Test
  void publicTopicList_ofThePlatformAdmin_showsNoTopicOfAnotherTenant() throws Exception {
    var result =
        mockMvc
            .perform(inTenant(0L, get("/topic")).with(authentication(platformAdmin())))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isIn(200, 204);
    assertThat(tenantsOf(listedTopicIds(result))).allMatch(tenant -> tenant == 0L);
  }

  @Test
  void publicActiveTopicList_ofThePlatformAdmin_showsNoTopicOfAnotherTenant() throws Exception {
    var result =
        mockMvc
            .perform(inTenant(0L, get("/topic/public")).with(authentication(platformAdmin())))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isIn(200, 204);
    assertThat(tenantsOf(listedTopicIds(result))).allMatch(tenant -> tenant == 0L);
  }

  @Test
  void publicTopicList_ofATenant2User_showsOnlyTenant2Topics() throws Exception {
    var result =
        mockMvc
            .perform(inTenant(TENANT_2, get("/topic")).with(authentication(userOfTenant2())))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    var ids = listedTopicIds(result);
    assertThat(ids).contains(TOPIC_OF_TENANT_2).doesNotContain(TOPIC_OF_TENANT_1);
    assertThat(tenantsOf(ids)).allMatch(tenant -> tenant == TENANT_2);
  }

  @Test
  void publicActiveTopicList_ofTenant2_showsOnlyTenant2Topics() throws Exception {
    var result = mockMvc.perform(inTenant(TENANT_2, get("/topic/public"))).andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    var ids = listedTopicIds(result);
    assertThat(ids).contains(TOPIC_OF_TENANT_2).doesNotContain(TOPIC_OF_TENANT_1);
    assertThat(tenantsOf(ids)).allMatch(tenant -> tenant == TENANT_2);
  }

  @Test
  void adminTopicList_ofThePlatformAdmin_stillShowsTheDefaultTopicTenant() throws Exception {
    var result =
        mockMvc
            .perform(inTenant(0L, get("/topicadmin")).with(authentication(platformAdmin())))
            .andReturn();

    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat(listedTopicIds(result))
        .contains(TOPIC_OF_TENANT_1)
        .doesNotContain(TOPIC_OF_TENANT_2);
  }

  @Test
  void platformAdminCanReadOnlyTheRequestedCataloguesIncludingEmptyOnes() throws Exception {
    mockMvc
        .perform(
            inTenant(0, get("/topic/batch/tenants"))
                .param("tenantIds", "2,33")
                .header("Accept-Language", "en")
                .with(authentication(platformAdmin())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].tenantId").value(2))
        .andExpect(jsonPath("$[0].topics.length()").value(2))
        .andExpect(jsonPath("$[0].topics[0].id").value(3))
        .andExpect(jsonPath("$[0].topics[1].id").value(TOPIC_OF_TENANT_2))
        .andExpect(jsonPath("$[0].topics[1].name").value("public-list-9321"))
        .andExpect(jsonPath("$[0].topics[1].internalIdentifier").value("public-list-9321"))
        .andExpect(jsonPath("$[0].topics[1].status").value("ACTIVE"))
        .andExpect(jsonPath("$[0].topics[1].description").value("d"))
        .andExpect(jsonPath("$[0].topics[1].titles").doesNotExist())
        .andExpect(jsonPath("$[1].tenantId").value(33))
        .andExpect(jsonPath("$[1].topics").isEmpty());
  }

  @Test
  void batchUsesOneQueryForTheMaximumSizeAndIncludesLocalizedInactiveTopics() throws Exception {
    var ids =
        LongStream.rangeClosed(1, 100).mapToObj(Long::toString).collect(Collectors.joining(","));
    var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    boolean wasEnabled = stats.isStatisticsEnabled();
    stats.setStatisticsEnabled(true);
    try {
      long before = stats.getPrepareStatementCount();
      mockMvc
          .perform(
              inTenant(0, get("/topic/batch/tenants"))
                  .param("tenantIds", ids)
                  .header("Accept-Language", "en")
                  .with(authentication(platformAdmin())))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.length()").value(100))
          .andExpect(jsonPath("$[0].tenantId").value(1))
          .andExpect(jsonPath("$[0].topics[0].name").value("en an active topic"))
          .andExpect(jsonPath("$[0].topics[1].name").value("en not an active topic"))
          .andExpect(jsonPath("$[0].topics[1].description").value("en description"))
          .andExpect(jsonPath("$[0].topics[1].status").value("INACTIVE"))
          .andExpect(jsonPath("$[1].tenantId").value(2))
          .andExpect(jsonPath("$[99].tenantId").value(100));
      assertThat(stats.getPrepareStatementCount() - before).isEqualTo(1);
    } finally {
      stats.setStatisticsEnabled(wasEnabled);
    }
  }

  @ParameterizedTest
  @CsvSource({
    "tenant-admin,1,0",
    "topic-admin,0,0",
    "technical,0,0",
    "tenant-admin,0,1",
    "tenant-admin,,0"
  })
  void batchRequiresPlatformRoleTokenAndRequestContext(
      String role, String tokenTenant, long requestTenant) throws Exception {
    var caller =
        new AuthenticationMockBuilder().withUserRole(role).withTenantId(tokenTenant).build();
    mockMvc
        .perform(
            inTenant(requestTenant, get("/topic/batch/tenants"))
                .param("tenantIds", "1,2")
                .with(authentication(caller)))
        .andExpect(status().isForbidden());
  }

  @Test
  void batchRejectsAnAdminTokenThatAlsoHasTheTechnicalRole() throws Exception {
    mockMvc
        .perform(batchWithRoles(0L, "tenant-admin", "technical"))
        .andExpect(status().isForbidden());
  }

  @Test
  void batchRejectsFractionalTenantClaimsThatWouldTruncateToZero() throws Exception {
    mockMvc.perform(batchWithRoles(0.5D, "tenant-admin")).andExpect(status().isForbidden());
  }

  @Test
  void batchAcceptsAPlatformAdminWithAnAdditionalAgencyAdminRole() throws Exception {
    mockMvc
        .perform(batchWithRoles(0L, "agency-admin", "tenant-admin"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].tenantId").value(1));
  }

  private static MockHttpServletRequestBuilder batchWithRoles(Number tokenTenant, String... roles) {
    return inTenant(0, get("/topic/batch/tenants"))
        .param("tenantIds", "1")
        .with(
            jwt()
                .jwt(
                    token ->
                        token
                            .claim("tenantId", tokenTenant)
                            .claim("realm_access", Map.of("roles", List.of(roles)))));
  }

  @Test
  void batchRequiresAuthentication() throws Exception {
    mockMvc
        .perform(inTenant(0, get("/topic/batch/tenants")).param("tenantIds", "1,2"))
        .andExpect(status().isUnauthorized());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "0", "2,-1", "3,3", "1,,2", "1,invalid"})
  void batchRejectsInvalidTenantIds(String ids) throws Exception {
    mockMvc
        .perform(
            inTenant(0, get("/topic/batch/tenants"))
                .param("tenantIds", ids)
                .with(authentication(platformAdmin())))
        .andExpect(status().isBadRequest());
  }

  @Test
  void batchRejectsMoreThanOneHundredTenantIds() throws Exception {
    var ids =
        LongStream.rangeClosed(1, 101).mapToObj(Long::toString).collect(Collectors.joining(","));
    mockMvc
        .perform(
            inTenant(0, get("/topic/batch/tenants"))
                .param("tenantIds", ids)
                .with(authentication(platformAdmin())))
        .andExpect(status().isBadRequest());
  }

  @Test
  void topicListFollowsForwardedTenantAndLanguageOnSuccessiveRequests() throws Exception {
    for (long tenantId : List.of(1L, 2L, 1L)) {
      var result =
          mockMvc
              .perform(
                  inTenant(tenantId, get("/topic"))
                      .header("Accept-Language", tenantId == 1 ? "en" : "de")
                      .with(authentication(platformAdmin())))
              .andExpect(status().isOk())
              .andReturn();
      assertThat(tenantsOf(listedTopicIds(result))).isNotEmpty().containsOnly(tenantId);
      assertThat(TenantContext.getCurrentTenant()).isNull();
      var names =
          objectMapper.readTree(result.getResponse().getContentAsString()).findValuesAsText("name");
      assertThat(names).contains(tenantId == 1 ? "en an active topic" : "de another topic");
    }
  }

  @Test
  void topicListRejectsMissingTenantWithoutExposingServerErrors() throws Exception {
    mockMvc
        .perform(get("/topic").with(authentication(platformAdmin())))
        .andExpect(status().isForbidden());
    assertThat(TenantContext.getCurrentTenant()).isNull();
  }

  @Test
  void batchRejectsContradictoryHeaderAndSubdomain() throws Exception {
    when(tenantService.getRestrictedTenantDataBySubdomain("organisation"))
        .thenReturn(new RestrictedTenantDTO().id(1L));
    mockMvc
        .perform(
            inTenant(0, get("http://organisation.example.org/topic/batch/tenants"))
                .param("tenantIds", "1,2")
                .with(authentication(platformAdmin())))
        .andExpect(status().isForbidden());
    assertThat(TenantContext.getCurrentTenant()).isNull();
  }

  private List<Long> listedTopicIds(MvcResult result) throws Exception {
    var ids = new ArrayList<Long>();
    var body = result.getResponse().getContentAsString();
    if (body.isBlank()) {
      return ids;
    }
    objectMapper.readTree(body).forEach(topic -> ids.add(topic.get("id").asLong()));
    return ids;
  }

  private List<Long> tenantsOf(List<Long> topicIds) {
    return topicIds.stream()
        .map(
            id ->
                jdbcTemplate.queryForObject(
                    "SELECT tenant_id FROM topic WHERE id = ?", Long.class, id))
        .toList();
  }

  private void insertTopic(long id, long tenantId) {
    jdbcTemplate.update(
        "INSERT INTO topic (id, tenant_id, name, description, status, create_date,"
            + " internal_identifier, titles_short, titles_long, titles_welcome, titles_dropdown,"
            + " slug) VALUES (?, ?, ?, '{\"de\":\"d\"}', 'ACTIVE', CURRENT_TIMESTAMP, ?,"
            + " '{\"de\":\"s\"}', '{\"de\":\"l\"}', 'w', 'dd', ?)",
        id,
        tenantId,
        "{\"de\":\"public-list-" + id + "\"}",
        "public-list-" + id,
        "public-list-" + id);
  }
}
