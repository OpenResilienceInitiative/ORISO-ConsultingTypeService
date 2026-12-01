package de.caritas.cob.consultingtypeservice.api.topicdefaults;

import static de.caritas.cob.consultingtypeservice.testHelper.TopicCsrfTestSupport.topicCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.caritas.cob.consultingtypeservice.ConsultingTypeServiceApplication;
import de.caritas.cob.consultingtypeservice.api.controller.AuthenticationMockBuilder;
import de.caritas.cob.consultingtypeservice.api.model.TopicEntity;
import de.caritas.cob.consultingtypeservice.api.model.TopicStatus;
import de.caritas.cob.consultingtypeservice.api.repository.TopicGroupRepository;
import de.caritas.cob.consultingtypeservice.api.repository.TopicRepository;
import de.caritas.cob.consultingtypeservice.api.service.TenantService;
import de.caritas.cob.consultingtypeservice.api.tenant.TenantContext;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.Authentication;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The platform admin's topic catalogue: categories with their names in every language, their
 * picture and the order of their topics, read and saved in one go. The registration reads the saved
 * order and pictures from the public topic-groups list.
 */
@SpringBootTest(classes = ConsultingTypeServiceApplication.class)
@TestPropertySource(properties = "spring.profiles.active=testing")
@TestPropertySource(properties = "multitenancy.enabled=false")
@TestPropertySource(properties = "feature.multitenancy.with.single.domain.enabled=true")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class TopicCatalogueAdminIT {

  private static final String CATALOGUE = "/topicadmin/catalogue";
  private static final String OWN_ICON = "data:image/png;base64,iVBORw0KGgo=";

  @Autowired private WebApplicationContext context;
  @Autowired private TopicRepository topicRepository;
  @Autowired private TopicGroupRepository topicGroupRepository;
  @Autowired private DefaultTopicSeeder defaultTopicSeeder;

  @MockitoBean TenantService tenantService;

  private final ObjectMapper objectMapper = new ObjectMapper();
  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    TenantContext.clear();
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    topicGroupRepository.deleteAll();
    topicRepository.deleteAll();
    defaultTopicSeeder.seedOrFillGaps();
  }

  private static Authentication platformAdmin() {
    return new AuthenticationMockBuilder().withUserRole("tenant-admin").withTenantId("0").build();
  }

  private static Authentication traegerAdmin() {
    return new AuthenticationMockBuilder().withUserRole("tenant-admin").withTenantId("5").build();
  }

  private Long idOf(String slug) {
    return topicRepository.findAll().stream()
        .filter(topic -> slug.equals(topic.getSlug()))
        .map(TopicEntity::getId)
        .findFirst()
        .orElseThrow();
  }

  private ObjectNode catalogue() throws Exception {
    var body =
        mockMvc
            .perform(get(CATALOGUE).with(authentication(platformAdmin())))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return (ObjectNode) objectMapper.readTree(body);
  }

  private static ObjectNode group(JsonNode catalogue, String germanName) {
    for (JsonNode group : catalogue.get("groups")) {
      if (germanName.equals(group.get("name").get("de").asText())) {
        return (ObjectNode) group;
      }
    }
    throw new AssertionError("no group " + germanName);
  }

  private static List<Long> ids(JsonNode array) {
    var ids = new ArrayList<Long>();
    array.forEach(node -> ids.add(node.asLong()));
    return ids;
  }

  @Test
  void catalogue_showsTheCaritasCategoriesInOrderWithTheirTopicsAndPictures() throws Exception {
    var catalogue = catalogue();

    assertThat(catalogue.get("groups")).hasSize(6);
    assertThat(catalogue.get("groups").get(0).get("name").get("de").asText()).isEqualTo("Alter");
    var family = group(catalogue, "Kinder, Jugend, Erwachsene, Schwangerschaft und Familie");
    assertThat(ids(family.get("topicIds")).subList(0, 2))
        .containsExactly(idOf("general-social-counselling"), idOf("parents-and-family"));
    assertThat(family.get("icon").asText()).isEqualTo("/service/topic/public/icons/cat-01.png");
    assertThat(catalogue.get("topics")).hasSize(20);
    assertThat(catalogue.get("topics").get(0).get("name").size()).isEqualTo(6);
  }

  @Test
  void savingTheCatalogue_keepsOrderNamesAndPictures_andTheRegistrationSeesThem() throws Exception {
    var catalogue = catalogue();
    var migration = group(catalogue, "Migration");
    var reversed = objectMapper.createArrayNode();
    var migrationIds = ids(migration.get("topicIds"));
    reversed.add(migrationIds.get(1)).add(migrationIds.get(0));
    migration.set("topicIds", reversed);
    ((ObjectNode) migration.get("name")).put("fr", "Migration et intégration");
    migration.put("icon", OWN_ICON);
    var groups = (ArrayNode) catalogue.get("groups");
    // Move "Migration" to the front.
    var reordered = objectMapper.createArrayNode().add(migration);
    groups.forEach(
        node -> {
          if (node != migration) {
            reordered.add(node);
          }
        });
    var change = objectMapper.createObjectNode();
    change.set("groups", reordered);
    change.set("topics", objectMapper.createArrayNode());

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(authentication(platformAdmin()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isOk());

    var saved = catalogue();
    assertThat(saved.get("groups").get(0).get("name").get("fr").asText())
        .isEqualTo("Migration et intégration");
    assertThat(ids(saved.get("groups").get(0).get("topicIds")))
        .containsExactly(migrationIds.get(1), migrationIds.get(0));
    mockMvc
        .perform(get("/topic-groups").accept(APPLICATION_JSON))
        .andExpect(jsonPath("$.data.items", hasSize(6)))
        .andExpect(jsonPath("$.data.items[0].name").value("Migration"))
        .andExpect(jsonPath("$.data.items[0].icon").value(OWN_ICON))
        .andExpect(jsonPath("$.data.items[0].topicIds[0]").value(migrationIds.get(1)));
  }

  @Test
  void removingACategory_keepsItsTopics() throws Exception {
    var catalogue = catalogue();
    var groups = (ArrayNode) catalogue.get("groups");
    groups.remove(0);
    var change = objectMapper.createObjectNode();
    change.set("groups", groups);
    change.set("topics", objectMapper.createArrayNode());

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(authentication(platformAdmin()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isOk());

    var saved = catalogue();
    assertThat(saved.get("groups")).hasSize(5);
    assertThat(saved.get("topics")).hasSize(20);
  }

  @Test
  void topicsChangedInTheCatalogue_areSavedWithTheirTranslationsAndIcon() throws Exception {
    var catalogue = catalogue();
    ObjectNode debt = null;
    for (JsonNode topic : catalogue.get("topics")) {
      if ("debt".equals(topic.get("slug").asText())) {
        debt = (ObjectNode) topic;
      }
    }
    ((ObjectNode) debt.get("name")).put("ti", "ዕዳ ምኽሪ");
    debt.put("icon", OWN_ICON);
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(debt));

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(authentication(platformAdmin()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isOk());

    var stored = topicRepository.findById(idOf("debt")).orElseThrow();
    assertThat(stored.getName()).contains("ዕዳ ምኽሪ");
    assertThat(stored.getIcon()).isEqualTo(OWN_ICON);
    assertThat(stored.getCustomized()).isTrue();
  }

  @Test
  void tenantTopicAdmin_cannotSaveThePlatformWideCategories() throws Exception {
    var change = objectMapper.createObjectNode();
    change.set("groups", objectMapper.createArrayNode());
    change.set("topics", objectMapper.createArrayNode());

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(
                    authentication(
                        new AuthenticationMockBuilder()
                            .withUserRole("topic-admin")
                            .withTenantId("5")
                            .build()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isForbidden());
    assertThat(topicGroupRepository.count()).isEqualTo(6);
  }

  @Test
  void categoryNames_areCleanedOfMarkup() throws Exception {
    var catalogue = catalogue();
    var first = (ObjectNode) catalogue.get("groups").get(0);
    ((ObjectNode) first.get("name")).put("en", "<script>alert(1)</script>Ageing");
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode());

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(authentication(platformAdmin()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isOk());

    assertThat(catalogue().get("groups").get(0).get("name").get("en").asText())
        .doesNotContain("<script>");
  }

  /** ORISO-ConsultingTypeService#207: names are plain text, the registration must show "&". */
  @Test
  void savingTheCatalogueTwice_keepsAmpersandsAndApostrophesAsTyped() throws Exception {
    var catalogue = catalogue();
    var debt = topicBySlug(catalogue, "debt");
    ((ObjectNode) debt.get("name")).put("en", "Debt & Money's Worth");
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(debt));
    save(change).andExpect(status().isOk());

    var reloaded = catalogue();
    var unchanged = objectMapper.createObjectNode();
    unchanged.set("groups", reloaded.get("groups"));
    unchanged.set("topics", objectMapper.createArrayNode().add(topicBySlug(reloaded, "debt")));
    save(unchanged).andExpect(status().isOk());

    var saved = catalogue();
    group(saved, "Gesundheit & Sucht");
    group(saved, "Besondere Lebenssituationen & Krisen");
    assertThat(topicBySlug(saved, "debt").get("name").get("en").asText())
        .isEqualTo("Debt & Money's Worth");
    assertThat(topicGroupRepository.findAll())
        .allSatisfy(stored -> assertThat(stored.getName()).doesNotContain("&amp;", "&#"));
    mockMvc
        .perform(get("/topic-groups").accept(APPLICATION_JSON))
        .andExpect(jsonPath("$.data.items[2].name").value("Gesundheit & Sucht"));
  }

  @Test
  void traegerAdmin_cannotSaveTheCatalogue() throws Exception {
    var change = objectMapper.createObjectNode();
    change.set("groups", objectMapper.createArrayNode());
    change.set("topics", objectMapper.createArrayNode());

    mockMvc
        .perform(
            put(CATALOGUE)
                .with(topicCsrf())
                .with(authentication(traegerAdmin()))
                .contentType(APPLICATION_JSON)
                .content(change.toString()))
        .andExpect(status().isForbidden());
  }

  private ObjectNode newTopic(long id, String germanName) {
    var topic = objectMapper.createObjectNode();
    topic.put("id", id);
    topic.set("name", objectMapper.createObjectNode().put("de", germanName));
    topic.set("description", objectMapper.createObjectNode().put("de", "Beschreibung"));
    return topic;
  }

  private ResultActions save(ObjectNode change) throws Exception {
    return mockMvc.perform(
        put(CATALOGUE)
            .with(topicCsrf())
            .with(authentication(platformAdmin()))
            .contentType(APPLICATION_JSON)
            .content(change.toString()));
  }

  private static ObjectNode topicBySlug(JsonNode catalogue, String slug) {
    for (JsonNode topic : catalogue.get("topics")) {
      if (slug.equals(topic.get("slug").asText())) {
        return (ObjectNode) topic;
      }
    }
    throw new AssertionError("no topic " + slug);
  }

  /*
   * Dev, 1 Dec 2026: a topic created as "Schulden" and renamed in the catalogue kept "Schulden" in
   * its titles, which the apps show. Renaming it as the Admin does (sending the topic back as
   * loaded, titles included) now moves the derived titles along.
   */
  @Test
  void renamingATopic_movesTitlesThatOnlyRepeatedTheOldName() throws Exception {
    var create = objectMapper.createObjectNode();
    create.set("groups", catalogue().get("groups"));
    create.set("topics", objectMapper.createArrayNode().add(newTopic(-1, "Umbenennen Alt")));
    save(create).andExpect(status().isOk());

    var catalogue = catalogue();
    var topic = topicBySlug(catalogue, "umbenennen-alt");
    ((ObjectNode) topic.get("name")).put("de", "Test – neues Thema");
    var rename = objectMapper.createObjectNode();
    rename.set("groups", catalogue.get("groups"));
    rename.set("topics", objectMapper.createArrayNode().add(topic));
    save(rename).andExpect(status().isOk());

    var stored = topicRepository.findById(idOf("umbenennen-alt")).orElseThrow();
    assertThat(stored.getTitlesLong())
        .contains("Test – neues Thema")
        .doesNotContain("Umbenennen Alt");
    assertThat(stored.getTitlesShort())
        .contains("Test – neues Thema")
        .doesNotContain("Umbenennen Alt");
    assertThat(stored.getTitlesDropdown()).isEqualTo("Test – neues Thema");
    assertThat(stored.getTitlesWelcome()).isEqualTo("Test – neues Thema");
  }

  @Test
  void aNewTopicPlacedInACategory_isCreatedAndShownThereInOneSave() throws Exception {
    var catalogue = catalogue();
    var migration = group(catalogue, "Migration");
    var migrationIds = ids(migration.get("topicIds"));
    var topicIds = objectMapper.createArrayNode().add(migrationIds.get(0)).add(-1);
    migrationIds.subList(1, migrationIds.size()).forEach(topicIds::add);
    migration.set("topicIds", topicIds);
    var topic = newTopic(-1, "Wohnen, Übergänge");
    ((ObjectNode) topic.get("name")).put("en", "Housing and transitions");
    topic.set("description", objectMapper.createObjectNode().put("de", "Hilfe rund ums Wohnen"));
    topic.put("icon", OWN_ICON);
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(topic));

    save(change).andExpect(status().isOk());

    var saved = catalogue();
    assertThat(saved.get("topics")).hasSize(21);
    var created = topicBySlug(saved, "wohnen-uebergaenge");
    var createdId = created.get("id").asLong();
    assertThat(createdId).isPositive();
    assertThat(created.get("name").get("de").asText()).isEqualTo("Wohnen, Übergänge");
    assertThat(created.get("name").get("en").asText()).isEqualTo("Housing and transitions");
    assertThat(created.get("description").get("de").asText()).isEqualTo("Hilfe rund ums Wohnen");
    assertThat(created.get("icon").asText()).isEqualTo(OWN_ICON);
    assertThat(created.get("status").asText()).isEqualToIgnoringCase("ACTIVE");
    assertThat(created.get("internalIdentifier").asText()).isEqualTo("wohnen-uebergaenge");
    assertThat(created.get("titles").get("short").get("de").asText())
        .isEqualTo("Wohnen, Übergänge");
    assertThat(created.get("titles").get("registrationDropdown").asText())
        .isEqualTo("Wohnen, Übergänge");
    assertThat(ids(group(saved, "Migration").get("topicIds")).subList(0, 2))
        .containsExactly(migrationIds.get(0), createdId);
  }

  @Test
  void aNewTopicWhoseSlugIsTaken_getsANumberedSlug() throws Exception {
    var catalogue = catalogue();
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set(
        "topics",
        objectMapper.createArrayNode().add(newTopic(-1, "Debt")).add(newTopic(-2, "DEBT!")));

    save(change).andExpect(status().isOk());

    var saved = catalogue();
    assertThat(topicBySlug(saved, "debt-2").get("id").asLong()).isNotEqualTo(idOf("debt"));
    assertThat(topicBySlug(saved, "debt-2").get("name").get("de").asText()).isEqualTo("Debt");
    assertThat(topicBySlug(saved, "debt-3").get("name").get("de").asText()).isEqualTo("DEBT!");
  }

  @Test
  void twoNewTopicsWithTheSameName_areAConflict() throws Exception {
    var catalogue = catalogue();
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set(
        "topics",
        objectMapper.createArrayNode().add(newTopic(-1, "Wohnen")).add(newTopic(-2, "Wohnen")));

    save(change).andExpect(status().isConflict());

    assertThat(topicRepository.count()).isEqualTo(20);
  }

  @Test
  void aNewTopicNamedLikeAnExistingOne_isAConflict() throws Exception {
    var catalogue = catalogue();
    var topic = newTopic(-1, "ignored");
    topic.set("name", topicBySlug(catalogue, "debt").get("name").deepCopy());
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(topic));

    save(change).andExpect(status().isConflict());

    assertThat(topicRepository.count()).isEqualTo(20);
  }

  /** Leaves only the given topic visible in the registration. */
  private void onlyVisible(String slug) {
    var topics = topicRepository.findAll();
    topics.forEach(
        topic ->
            topic.setStatus(
                slug.equals(topic.getSlug()) ? TopicStatus.ACTIVE : TopicStatus.INACTIVE));
    topicRepository.saveAll(topics);
  }

  private ResultActions swapVisibility(boolean hideFirst) throws Exception {
    var catalogue = catalogue();
    var hidden = topicBySlug(catalogue, "debt").put("status", "INACTIVE");
    var shown = topicBySlug(catalogue, "parents-and-family").put("status", "ACTIVE");
    var topics = objectMapper.createArrayNode();
    if (hideFirst) {
      topics.add(hidden).add(shown);
    } else {
      topics.add(shown).add(hidden);
    }
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", topics);
    return save(change);
  }

  private TopicStatus statusOf(String slug) {
    return topicRepository.findById(idOf(slug)).orElseThrow().getStatus();
  }

  @Test
  void hidingTheLastVisibleTopicWhileShowingAnother_isAllowed_whenTheHiddenOneComesFirst()
      throws Exception {
    onlyVisible("debt");

    swapVisibility(true).andExpect(status().isOk());

    assertThat(statusOf("debt")).isEqualTo(TopicStatus.INACTIVE);
    assertThat(statusOf("parents-and-family")).isEqualTo(TopicStatus.ACTIVE);
  }

  @Test
  void hidingTheLastVisibleTopicWhileShowingAnother_isAllowed_whenTheShownOneComesFirst()
      throws Exception {
    onlyVisible("debt");

    swapVisibility(false).andExpect(status().isOk());

    assertThat(statusOf("debt")).isEqualTo(TopicStatus.INACTIVE);
    assertThat(statusOf("parents-and-family")).isEqualTo(TopicStatus.ACTIVE);
  }

  @Test
  void aSaveThatLeavesNoVisibleTopic_isRejectedAndChangesNothing() throws Exception {
    onlyVisible("debt");
    var catalogue = catalogue();
    var hidden = topicBySlug(catalogue, "debt").put("status", "INACTIVE");
    ((ObjectNode) hidden.get("name")).put("en", "Changed");
    var renamed = topicBySlug(catalogue, "parents-and-family");
    ((ObjectNode) renamed.get("name")).put("en", "Also changed");
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(renamed).add(hidden));

    save(change).andExpect(status().isConflict());

    assertThat(statusOf("debt")).isEqualTo(TopicStatus.ACTIVE);
    assertThat(topicRepository.findById(idOf("parents-and-family")).orElseThrow().getName())
        .doesNotContain("Also changed");
    assertThat(topicRepository.findById(idOf("debt")).orElseThrow().getName())
        .doesNotContain("Changed");
  }

  @Test
  void aNewTopicWithoutAGermanName_isRejected() throws Exception {
    var catalogue = catalogue();
    var topic = newTopic(-1, "");
    ((ObjectNode) topic.get("name")).remove("de");
    ((ObjectNode) topic.get("name")).put("en", "Housing");
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(topic));

    save(change).andExpect(status().isBadRequest());

    assertThat(topicRepository.count()).isEqualTo(20);
  }

  @Test
  void aCategoryReferencingANewTopicThatIsNotSent_isRejected() throws Exception {
    var catalogue = catalogue();
    ((ArrayNode) group(catalogue, "Migration").get("topicIds")).add(-5);
    var change = objectMapper.createObjectNode();
    change.set("groups", catalogue.get("groups"));
    change.set("topics", objectMapper.createArrayNode().add(newTopic(-1, "Wohnen")));

    save(change).andExpect(status().isBadRequest());

    assertThat(topicRepository.count()).isEqualTo(20);
  }
}
