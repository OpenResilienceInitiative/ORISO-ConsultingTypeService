package de.caritas.cob.consultingtypeservice.api.converter;

import static de.caritas.cob.consultingtypeservice.api.util.JsonConverter.convertMapFromJson;
import static de.caritas.cob.consultingtypeservice.api.util.JsonConverter.convertToJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.caritas.cob.consultingtypeservice.api.model.*;
import de.caritas.cob.consultingtypeservice.api.service.TranslationService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.val;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TopicConverterTest {

  @Mock private TranslationService translationService;
  @InjectMocks TopicConverter topicConverter;

  @Test
  void toEntity_should_convertToEntityAndBackToMultilingualDTO() {
    // given
    final var topicDTO =
        new TopicMultilingualDTO()
            .id(1L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier")
            .name(translateableMapWithGermanEntryFor("name"))
            .slug("slug")
            .titles(
                new TitlesMultilingualDTO()
                    ._short(translateableMapWithGermanEntryFor("ts"))
                    ._long(translateableMapWithGermanEntryFor("tl"))
                    .registrationDropdown("td")
                    .welcome("tw"))
            .description(translateableMapWithGermanEntryFor("desc"));

    // when
    final var entity = topicConverter.toEntity(topicDTO);

    // then
    final TopicDTO actual = topicConverter.toDTO(entity);
    assertThat(actual.getName()).isEqualTo(topicDTO.getName().get("de"));
    assertThat(actual.getSlug()).isEqualTo(topicDTO.getSlug());
    assertThat(actual.getDescription()).isEqualTo(topicDTO.getDescription().get("de"));
    assertThat(actual.getTitles().getShort()).isEqualTo("ts");
    assertThat(actual.getTitles().getLong()).isEqualTo("tl");
    assertThat(actual.getTitles().getRegistrationDropdown()).isEqualTo("td");
    assertThat(actual.getTitles().getWelcome()).isEqualTo("tw");
  }

  @Test
  void toMultilingualDTO_Should_sayWhichTraegerOwnsTheTopic() {
    final var topic = new TopicEntity();
    topic.setTenantId(7L);
    topic.setStatus(TopicStatus.ACTIVE);
    topic.setName(convertToJson(translateableMapWithGermanEntryFor("name")));

    assertThat(topicConverter.toMultilingualDTO(topic).getTenantId()).isEqualTo(7L);
  }

  @Test
  void toEntityUpdate_Should_keepTheOwningTraeger_When_dtoNamesAnotherOne() {
    final var stored = new TopicEntity();
    stored.setTenantId(7L);
    final var update =
        new TopicMultilingualDTO()
            .tenantId(8L)
            .status(TopicStatus.ACTIVE.toString())
            .name(translateableMapWithGermanEntryFor("name"))
            .description(translateableMapWithGermanEntryFor("desc"));

    assertThat(topicConverter.toEntity(stored, update).getTenantId()).isEqualTo(7L);
  }

  @Test
  void toEntityUpdate_Should_keepStoredValues_When_dtoOmitsOptionalFields() {
    // given: a stored topic with slug, titles, welcome message and fallback agency
    final var stored = new TopicEntity();
    stored.setSlug("debt");
    stored.setTitlesShort("{\"de\":\"ts\"}");
    stored.setTitlesLong("{\"de\":\"tl\"}");
    stored.setTitlesWelcome("tw");
    stored.setTitlesDropdown("td");
    stored.setWelcomeMessage("welcome");
    stored.setFallbackAgencyId(42);
    stored.setFallbackUrl("https://example.org");

    // and an update body shaped like the Admin form: no slug, titles or fallback fields
    final var update =
        new TopicMultilingualDTO()
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier")
            .name(translateableMapWithGermanEntryFor("name"))
            .description(translateableMapWithGermanEntryFor("new desc"));

    // when
    final var entity = topicConverter.toEntity(stored, update);

    // then
    assertThat(entity.getSlug()).isEqualTo("debt");
    assertThat(entity.getTitlesShort()).isEqualTo("{\"de\":\"ts\"}");
    assertThat(entity.getTitlesLong()).isEqualTo("{\"de\":\"tl\"}");
    assertThat(entity.getTitlesWelcome()).isEqualTo("tw");
    assertThat(entity.getTitlesDropdown()).isEqualTo("td");
    assertThat(entity.getWelcomeMessage()).isEqualTo("welcome");
    assertThat(entity.getFallbackAgencyId()).isEqualTo(42);
    assertThat(entity.getFallbackUrl()).isEqualTo("https://example.org");
    assertThat(entity.getDescription()).contains("new desc");
  }

  @Test
  void toEntityUpdate_Should_overwriteStoredValues_When_dtoCarriesThem() {
    // given
    final var stored = new TopicEntity();
    stored.setSlug("debt");
    stored.setWelcomeMessage("welcome");
    stored.setFallbackAgencyId(42);
    stored.setFallbackUrl("https://example.org");

    final var update =
        new TopicMultilingualDTO()
            .status(TopicStatus.ACTIVE.toString())
            .name(translateableMapWithGermanEntryFor("name"))
            .description(translateableMapWithGermanEntryFor("desc"))
            .slug("debt-advice")
            .welcomeMessage("hello")
            .fallbackAgencyId(7)
            .fallbackUrl("https://example.com");

    // when
    final var entity = topicConverter.toEntity(stored, update);

    // then
    assertThat(entity.getSlug()).isEqualTo("debt-advice");
    assertThat(entity.getWelcomeMessage()).isEqualTo("hello");
    assertThat(entity.getFallbackAgencyId()).isEqualTo(7);
    assertThat(entity.getFallbackUrl()).isEqualTo("https://example.com");
  }

  /*
   * Dev, 1 Dec 2026: topic 21 was renamed from "Schulden" to "Test – neues Thema" in the topic
   * catalogue, but its titles (long, short, registration dropdown, welcome) kept saying "Schulden",
   * and the apps show those titles. Titles that only repeated the old name now follow the new one.
   */
  private static TopicEntity storedSchulden() {
    final var stored = new TopicEntity();
    stored.setName(convertToJson(Map.of("de", "Schulden", "en", "Debt")));
    stored.setTitlesLong(convertToJson(Map.of("de", "Schulden", "en", "Debt")));
    stored.setTitlesShort(convertToJson(Map.of("de", "Schulden", "en", "Debt")));
    stored.setTitlesDropdown("Schulden");
    stored.setTitlesWelcome("Schulden");
    return stored;
  }

  private static TopicMultilingualDTO renamed(Map<String, String> name) {
    return new TopicMultilingualDTO()
        .status(TopicStatus.ACTIVE.toString())
        .name(new HashMap<>(name))
        .description(translateableMapWithGermanEntryFor("desc"));
  }

  @Test
  void toEntityUpdate_Should_letTitlesFollowTheName_When_theyOnlyRepeatedTheOldName() {
    final var entity =
        topicConverter.toEntity(
            storedSchulden(), renamed(Map.of("de", "Test – neues Thema", "en", "Debt")));

    assertThat(convertMapFromJson(entity.getTitlesLong()))
        .containsEntry("de", "Test – neues Thema")
        .containsEntry("en", "Debt");
    assertThat(convertMapFromJson(entity.getTitlesShort()))
        .containsEntry("de", "Test – neues Thema")
        .containsEntry("en", "Debt");
    assertThat(entity.getTitlesDropdown()).isEqualTo("Test – neues Thema");
    assertThat(entity.getTitlesWelcome()).isEqualTo("Test – neues Thema");
  }

  @Test
  void toEntityUpdate_Should_followTheName_perLanguage() {
    final var entity =
        topicConverter.toEntity(
            storedSchulden(), renamed(Map.of("de", "Schulden", "en", "Debt advice")));

    assertThat(convertMapFromJson(entity.getTitlesLong()))
        .containsEntry("de", "Schulden")
        .containsEntry("en", "Debt advice");
    assertThat(entity.getTitlesDropdown()).isEqualTo("Schulden");
    assertThat(entity.getTitlesWelcome()).isEqualTo("Schulden");
  }

  @Test
  void toEntityUpdate_Should_keepTitlesAnAdminSetOnPurpose() {
    final var stored = storedSchulden();
    stored.setTitlesShort(convertToJson(Map.of("de", "Geld", "en", "Debt")));
    stored.setTitlesWelcome("Willkommen zur Schuldnerberatung");
    stored.setTitlesDropdown("Schulden und Geld");

    final var entity =
        topicConverter.toEntity(stored, renamed(Map.of("de", "Finanzen", "en", "Debt")));

    assertThat(convertMapFromJson(entity.getTitlesShort())).containsEntry("de", "Geld");
    assertThat(convertMapFromJson(entity.getTitlesLong())).containsEntry("de", "Finanzen");
    // A welcome sentence is left as it is: replacing a word inside German compounds and
    // grammar ("zur Schuldnerberatung") would produce wrong text.
    assertThat(entity.getTitlesWelcome()).isEqualTo("Willkommen zur Schuldnerberatung");
    assertThat(entity.getTitlesDropdown()).isEqualTo("Schulden und Geld");
  }

  @Test
  void toEntityUpdate_Should_followTheName_When_theAdminSendsTheOldTitlesBack() {
    // The catalogue echoes the titles it loaded; they still say the old name.
    final var update =
        renamed(Map.of("de", "Test – neues Thema", "en", "Debt"))
            .titles(
                new TitlesMultilingualDTO()
                    ._long(Map.of("de", "Schulden", "en", "Debt"))
                    ._short(Map.of("de", "Schulden", "en", "Debt"))
                    .registrationDropdown("Schulden")
                    .welcome("Schulden"));

    final var entity = topicConverter.toEntity(storedSchulden(), update);

    assertThat(convertMapFromJson(entity.getTitlesLong()))
        .containsEntry("de", "Test – neues Thema");
    assertThat(entity.getTitlesDropdown()).isEqualTo("Test – neues Thema");
    assertThat(entity.getTitlesWelcome()).isEqualTo("Test – neues Thema");
  }

  @Test
  void toEntityUpdate_Should_addATitle_When_aNewLanguageGetsAName() {
    final var entity =
        topicConverter.toEntity(
            storedSchulden(), renamed(Map.of("de", "Schulden", "en", "Debt", "uk", "Борги")));

    assertThat(convertMapFromJson(entity.getTitlesLong())).containsEntry("uk", "Борги");
    assertThat(convertMapFromJson(entity.getTitlesShort())).containsEntry("uk", "Борги");
  }

  @Test
  void toEntityUpdate_Should_leaveTitlesAlone_When_theNameIsUnchanged() {
    final var stored = storedSchulden();
    stored.setTitlesLong(convertToJson(Map.of("de", "Schuldnerberatung")));

    final var entity =
        topicConverter.toEntity(stored, renamed(Map.of("de", "Schulden", "en", "Debt")));

    assertThat(convertMapFromJson(entity.getTitlesLong()))
        .containsExactlyEntriesOf(Map.of("de", "Schuldnerberatung"));
  }

  private static Map<String, String> translateableMapWithGermanEntryFor(String value) {
    final Map<String, String> description = new HashMap<>();
    description.put("de", value);
    return description;
  }

  @Test
  void toDTOList_Should_convertCollectionOfTopicEntitiesToListOfTopicDTOsWithCorrectLang() {
    // given
    when(translationService.getLanguagePreferences()).thenReturn(List.of("en", "de"));
    final var topicEntity1 =
        TopicEntity.builder()
            .id(1L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier")
            .name("{\"de\":\"name de\", \"en\":\"name en\"}")
            .description("{\"de\":\"desc de\", \"en\":\"desc en\"}")
            .slug("slug")
            .titlesShort("{\"de\":\"ts\", \"en\":\"ts en\"}")
            .titlesLong("{\"de\":\"tl\", \"en\":\"tl en\"}")
            .titlesWelcome("tw")
            .titlesDropdown("td")
            .build();
    final var topicEntity2 =
        TopicEntity.builder()
            .id(2L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier 2")
            .name("{\"de\":\"name 2 de\", \"en\":\"name 2 en\"}")
            .description("{\"de\":\"desc 2 de\", \"en\":\"desc 2 en\"}")
            .slug("slug")
            .titlesShort("{\"de\":\"ts\", \"en\":\"ts en\"}")
            .titlesLong("{\"de\":\"tl\", \"en\":\"tl en\"}")
            .titlesDropdown("td")
            .titlesWelcome("tw")
            .build();

    val titles = new TitlesDTO()._short("ts")._long("tl").registrationDropdown("td").welcome("tw");
    final var topicDTO1 =
        new TopicDTO()
            .id(1L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier")
            .name("name de")
            .slug("slug")
            .titles(titles)
            .description("desc de");
    final var topicDTO2 =
        new TopicDTO()
            .id(2L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier 2")
            .name("name 2 de")
            .slug("slug")
            .titles(titles)
            .description("desc 2 de");

    when(translationService.getLanguagePreferences()).thenReturn(List.of("de"));
    // when
    final var entities = topicConverter.toDTOList(List.of(topicEntity1, topicEntity2));

    // then
    assertThat(entities).containsExactly(topicDTO1, topicDTO2);
  }

  @Test
  void
      toDTOList_Should_convertCollectionOfTopicEntitiesToListOfTopicDTOsWithDE_When_languageIsNotProvided() {
    // given
    when(translationService.getLanguagePreferences()).thenReturn(List.of());
    final var topicEntity1 =
        TopicEntity.builder()
            .id(1L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier")
            .name("{\"de\":\"name de\", \"en\":\"name en\"}")
            .description("{\"de\":\"desc de\", \"en\":\"desc en\"}")
            .slug("slug")
            .titlesShort("{\"de\":\"ts\", \"en\":\"ts en\"}")
            .titlesLong("{\"de\":\"tl\", \"en\":\"tl en\"}")
            .titlesDropdown("td")
            .titlesWelcome("tw")
            .build();
    final var topicEntity2 =
        TopicEntity.builder()
            .id(2L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier 2")
            .name("{\"de\":\"name 2 de\", \"en\":\"name 2 en\"}")
            .description("{\"de\":\"desc 2 de\", \"en\":\"desc 2 en\"}")
            .slug("slug")
            .titlesShort("{\"de\":\"ts\", \"en\":\"ts en\"}")
            .titlesLong("{\"de\":\"tl\", \"en\":\"tl en\"}")
            .titlesDropdown("td")
            .titlesWelcome("tw")
            .build();

    val titles = new TitlesDTO().registrationDropdown("td").welcome("tw")._long("tl")._short("ts");
    final var topicDTO1 =
        new TopicDTO()
            .id(1L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier")
            .name("name de")
            .slug("slug")
            .titles(titles)
            .description("desc de");
    final var topicDTO2 =
        new TopicDTO()
            .id(2L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier 2")
            .name("name 2 de")
            .slug("slug")
            .titles(titles)
            .description("desc 2 de");

    when(translationService.getLanguagePreferences()).thenReturn(List.of("de"));
    // when
    final var entities = topicConverter.toDTOList(List.of(topicEntity1, topicEntity2));

    // then
    assertThat(entities).containsExactly(topicDTO1, topicDTO2);
  }

  @Test
  void
      toMultilingualDTOList_Should_convertCollectionOfTopicEntitiesToListOfTopicMultilingualDTOs() {
    // given
    val titles =
        new TitlesMultilingualDTO()
            ._long(translateableMapWithGermanEntryFor("l"))
            ._short(translateableMapWithGermanEntryFor("s"))
            .registrationDropdown("r")
            .welcome("w");
    final var topicEntity1 =
        TopicEntity.builder()
            .id(1L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier")
            .name("{\"de\":\"name de\", \"en\":\"name en\"}")
            .description("{\"de\":\"desc de\", \"en\":\"desc en\"}")
            .slug("slug")
            .titlesLong(convertToJson(titles.getLong()))
            .titlesShort(convertToJson(titles.getShort()))
            .titlesDropdown(titles.getRegistrationDropdown())
            .titlesWelcome(titles.getWelcome())
            .build();
    final var topicEntity2 =
        TopicEntity.builder()
            .id(2L)
            .status(TopicStatus.ACTIVE)
            .internalIdentifier("identifier 2")
            .name("{\"de\":\"name 2 de\", \"en\":\"name 2 en\"}")
            .description("{\"de\":\"desc 2 de\", \"en\":\"desc 2 en\"}")
            .slug("slug")
            .titlesLong(convertToJson(titles.getLong()))
            .titlesShort(convertToJson(titles.getShort()))
            .titlesWelcome(titles.getWelcome())
            .titlesDropdown(titles.getRegistrationDropdown())
            .build();

    final Map<String, String> name1 = new HashMap<>();
    name1.put("de", "name de");
    name1.put("en", "name en");
    final Map<String, String> description1 = new HashMap<>();
    description1.put("de", "desc de");
    description1.put("en", "desc en");
    final Map<String, String> name2 = new HashMap<>();
    name2.put("de", "name 2 de");
    name2.put("en", "name 2 en");
    final Map<String, String> description2 = new HashMap<>();
    description2.put("de", "desc 2 de");
    description2.put("en", "desc 2 en");
    final var topicDTO1 =
        new TopicMultilingualDTO()
            .id(1L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier")
            .name(name1)
            .description(description1)
            .slug("slug")
            .titles(titles);
    final var topicDTO2 =
        new TopicMultilingualDTO()
            .id(2L)
            .status(TopicStatus.ACTIVE.toString())
            .internalIdentifier("identifier 2")
            .name(name2)
            .description(description2)
            .slug("slug")
            .titles(titles);

    // when
    final var entities = topicConverter.toMultilingualDTOList(List.of(topicEntity1, topicEntity2));

    // then
    assertThat(entities).containsExactly(topicDTO1, topicDTO2);
  }
}
