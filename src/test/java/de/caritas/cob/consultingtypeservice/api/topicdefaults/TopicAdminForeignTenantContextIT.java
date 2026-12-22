package de.caritas.cob.consultingtypeservice.api.topicdefaults;

import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.topicCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.caritas.cob.consultingtypeservice.ConsultingTypeServiceApplication;
import de.caritas.cob.consultingtypeservice.api.controller.AuthenticationMockBuilder;
import de.caritas.cob.consultingtypeservice.api.model.TopicEntity;
import de.caritas.cob.consultingtypeservice.api.repository.TopicGroupRepository;
import de.caritas.cob.consultingtypeservice.api.repository.TopicRepository;
import de.caritas.cob.consultingtypeservice.api.service.TenantService;
import de.caritas.cob.consultingtypeservice.api.tenant.TenantContext;
import de.caritas.cob.consultingtypeservice.tenantservice.generated.web.model.RestrictedTenantDTO;
import de.caritas.cob.consultingtypeservice.tenantservice.generated.web.model.Settings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.Authentication;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * A topic admin manages the topics of their own Träger only. The seeded topics belong to tenant 1;
 * the caller's token says tenant 5. The request must not gain tenant 1's topics by naming tenant 1
 * as its tenant context, neither through the internal header nor through the host.
 */
@SpringBootTest(classes = ConsultingTypeServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@TestPropertySource(properties = "multitenancy.enabled=true")
@TestPropertySource(
    properties =
        "consulting.types.json.path=src/test/resources/consulting-type-settings-tenant-specific")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TopicAdminForeignTenantContextIT {

  private static final String OWNER_TENANT = "1";
  private static final String OWNER_HOST = "traeger-one.example.org";

  @Autowired private WebApplicationContext context;
  @Autowired private TopicRepository topicRepository;
  @Autowired private TopicGroupRepository topicGroupRepository;
  @Autowired private DefaultTopicSeeder defaultTopicSeeder;
  @MockitoBean TenantService tenantService;

  private final ObjectMapper objectMapper = new ObjectMapper();
  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    TenantContext.setCurrentTenant(0L);
    topicGroupRepository.deleteAll();
    topicRepository.deleteAll();
    defaultTopicSeeder.seedOrFillGaps();
    when(tenantService.getRestrictedTenantDataNoCache(anyLong()))
        .thenReturn(new RestrictedTenantDTO().settings(new Settings().featureTopicsEnabled(true)));
    when(tenantService.getRestrictedTenantData(anyLong()))
        .thenReturn(new RestrictedTenantDTO().settings(new Settings().featureTopicsEnabled(true)));
    when(tenantService.getRestrictedTenantDataBySubdomain("traeger-one"))
        .thenReturn(
            new RestrictedTenantDTO().id(1L).settings(new Settings().featureTopicsEnabled(true)));
  }

  @AfterEach
  void cleanUp() {
    TenantContext.clear();
  }

  @Test
  void theTopicAdminOfTheOwningTenant_readsAndChangesTheTopic() throws Exception {
    var debt = seededTopic("debt");

    assertThat(status(viaHeader(get("/topicadmin/" + debt.getId())), topicAdminOf("1")))
        .isEqualTo(200);
    assertThat(status(viaHeader(change(debt)), topicAdminOf("1"))).isEqualTo(200);

    assertThat(seededTopic("debt").getName()).contains("Fremd");
  }

  @Test
  void aTopicAdminOfAnotherTenant_gainsNothingByNamingTheOwnersTenantInTheHeader()
      throws Exception {
    var debt = seededTopic("debt");

    assertThat(status(viaHeader(get("/topicadmin")), topicAdminOf("5"))).isIn(403, 404);
    assertThat(status(viaHeader(get("/topicadmin/" + debt.getId())), topicAdminOf("5")))
        .isIn(403, 404);
    assertThat(status(viaHeader(change(debt)), topicAdminOf("5"))).isIn(403, 404);

    assertThat(seededTopic("debt").getName()).doesNotContain("Fremd");
  }

  @Test
  void aTopicAdminOfAnotherTenant_gainsNothingByCallingUnderTheOwnersHost() throws Exception {
    var debt = seededTopic("debt");

    assertThat(status(viaHost(get("/topicadmin")), topicAdminOf("5"))).isIn(403, 404);
    assertThat(status(viaHost(get("/topicadmin/" + debt.getId())), topicAdminOf("5")))
        .isIn(403, 404);
    assertThat(status(viaHost(change(debt)), topicAdminOf("5"))).isIn(403, 404);

    assertThat(seededTopic("debt").getName()).doesNotContain("Fremd");
  }

  private int status(MockHttpServletRequestBuilder request, Authentication caller)
      throws Exception {
    return mockMvc
        .perform(request.with(authentication(caller)))
        .andReturn()
        .getResponse()
        .getStatus();
  }

  private static MockHttpServletRequestBuilder viaHeader(MockHttpServletRequestBuilder request) {
    return request.header("tenantId", OWNER_TENANT);
  }

  private static MockHttpServletRequestBuilder viaHost(MockHttpServletRequestBuilder request) {
    return request.with(
        servletRequest -> {
          servletRequest.setServerName(OWNER_HOST);
          return servletRequest;
        });
  }

  private MockHttpServletRequestBuilder change(TopicEntity stored) {
    var topic = objectMapper.createObjectNode();
    topic.set("name", objectMapper.createObjectNode().put("de", "Fremd"));
    topic.set("description", objectMapper.createObjectNode().put("de", "Fremd"));
    topic.put("status", "ACTIVE");
    topic.put("internalIdentifier", "fremd");
    return put("/topicadmin/" + stored.getId())
        .with(topicCsrf())
        .contentType(APPLICATION_JSON)
        .content(topic.toString());
  }

  private static Authentication topicAdminOf(String tenantId) {
    return new AuthenticationMockBuilder()
        .withUserRole("topic-admin")
        .withTenantId(tenantId)
        .build();
  }

  private TopicEntity seededTopic(String slug) {
    TenantContext.setCurrentTenant(0L);
    return topicRepository.findAll().stream()
        .filter(topic -> slug.equals(topic.getSlug()))
        .findFirst()
        .orElseThrow();
  }
}
