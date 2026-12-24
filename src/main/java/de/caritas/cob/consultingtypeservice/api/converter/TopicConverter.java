package de.caritas.cob.consultingtypeservice.api.converter;

import static de.caritas.cob.consultingtypeservice.api.util.JsonConverter.convertMapFromJson;
import static de.caritas.cob.consultingtypeservice.api.util.JsonConverter.convertToJson;
import static de.caritas.cob.consultingtypeservice.api.util.TranslationUtils.getTranslatedStringFromMap;

import de.caritas.cob.consultingtypeservice.api.model.TenantTopicDTO;
import de.caritas.cob.consultingtypeservice.api.model.TenantTopicsDTO;
import de.caritas.cob.consultingtypeservice.api.model.TitlesDTO;
import de.caritas.cob.consultingtypeservice.api.model.TitlesMultilingualDTO;
import de.caritas.cob.consultingtypeservice.api.model.TopicDTO;
import de.caritas.cob.consultingtypeservice.api.model.TopicEntity;
import de.caritas.cob.consultingtypeservice.api.model.TopicMultilingualDTO;
import de.caritas.cob.consultingtypeservice.api.model.TopicStatus;
import de.caritas.cob.consultingtypeservice.api.repository.TopicRepository.TenantTopicRow;
import de.caritas.cob.consultingtypeservice.api.service.TranslationService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class TopicConverter {

  private static final String GERMAN = "de";

  private final @NonNull TranslationService translationService;

  public TopicDTO toDTO(final TopicEntity topic, final List<String> lang) {
    final var topicDTO =
        new TopicDTO()
            .id(topic.getId())
            .name(getTranslatedStringFromMap(topic.getName(), lang))
            .slug(topic.getSlug())
            .description(getTranslatedStringFromMap(topic.getDescription(), lang))
            .status(topic.getStatus().name())
            .fallbackAgencyId(topic.getFallbackAgencyId())
            .fallbackUrl(topic.getFallbackUrl())
            .welcomeMessage(topic.getWelcomeMessage())
            .titles(toTitlesDTO(topic, lang))
            .icon(topic.getIcon())
            .internalIdentifier(topic.getInternalIdentifier());
    if (topic.getCreateDate() != null) {
      topicDTO.setCreateDate(topic.getCreateDate().toString());
    }
    if (topic.getUpdateDate() != null) {
      topicDTO.setUpdateDate(topic.getUpdateDate().toString());
    }
    return topicDTO;
  }

  public TopicDTO toDTO(final TopicEntity topic) {
    final List<String> lang = translationService.getLanguagePreferences();
    return toDTO(topic, lang);
  }

  private static TitlesDTO toTitlesDTO(TopicEntity topic, List<String> lang) {
    return new TitlesDTO()
        ._short(getTranslatedStringFromMap(topic.getTitlesShort(), lang))
        ._long(getTranslatedStringFromMap(topic.getTitlesLong(), lang))
        .welcome(topic.getTitlesWelcome())
        .registrationDropdown(topic.getTitlesDropdown());
  }

  public TopicMultilingualDTO toMultilingualDTO(final TopicEntity topic) {
    final var topicMultilingualDTO =
        new TopicMultilingualDTO()
            .id(topic.getId())
            .tenantId(topic.getTenantId())
            .name(convertMapFromJson(topic.getName()))
            .slug(topic.getSlug())
            .description(convertMapFromJson(topic.getDescription()))
            .status(topic.getStatus().name())
            .fallbackAgencyId(topic.getFallbackAgencyId())
            .fallbackUrl(topic.getFallbackUrl())
            .welcomeMessage(topic.getWelcomeMessage())
            .titles(toMultilingualTitlesDTO(topic))
            .icon(topic.getIcon())
            .internalIdentifier(topic.getInternalIdentifier());
    if (topic.getCreateDate() != null) {
      topicMultilingualDTO.setCreateDate(topic.getCreateDate().toString());
    }
    if (topic.getUpdateDate() != null) {
      topicMultilingualDTO.setUpdateDate(topic.getUpdateDate().toString());
    }
    return topicMultilingualDTO;
  }

  private TitlesMultilingualDTO toMultilingualTitlesDTO(TopicEntity topic) {
    return new TitlesMultilingualDTO()
        ._short(convertMapFromJson(topic.getTitlesShort()))
        ._long(convertMapFromJson(topic.getTitlesLong()))
        .welcome(topic.getTitlesWelcome())
        .registrationDropdown(topic.getTitlesDropdown());
  }

  public List<TopicMultilingualDTO> toMultilingualDTOList(
      final Collection<TopicEntity> topicEntities) {
    return topicEntities.stream().map(this::toMultilingualDTO).collect(Collectors.toList());
  }

  public List<TopicDTO> toDTOList(final Collection<TopicEntity> topicEntities) {
    final List<String> lang = translationService.getLanguagePreferences();
    return topicEntities.stream().map(topic -> toDTO(topic, lang)).collect(Collectors.toList());
  }

  /** Resolve the language once for the ordered catalogues, including empty ones. */
  public List<TenantTopicsDTO> toTenantTopics(List<Long> tenantIds, List<TenantTopicRow> rows) {
    var languages = translationService.getLanguagePreferences();
    var catalogues = new LinkedHashMap<Long, TenantTopicsDTO>();
    for (Long tenantId : tenantIds) {
      catalogues.put(tenantId, new TenantTopicsDTO(tenantId, new ArrayList<>()));
    }
    for (var row : rows) {
      var topic =
          new TenantTopicDTO()
              .id(row.id())
              .name(getTranslatedStringFromMap(row.name(), languages))
              .description(getTranslatedStringFromMap(row.description(), languages))
              .internalIdentifier(row.internalIdentifier())
              .status(row.status().name());
      catalogues.get(row.tenantId()).addTopicsItem(topic);
    }
    return List.copyOf(catalogues.values());
  }

  private void titlesToEntity(TopicMultilingualDTO topicDTO, TopicEntity topicEntity) {
    TitlesMultilingualDTO titles = topicDTO.getTitles();
    if (titles != null) {
      topicEntity.setTitlesShort(convertToJson(titles.getShort()));
      topicEntity.setTitlesLong(convertToJson(titles.getLong()));
      // Plain strings, read back as they are (not JSON).
      topicEntity.setTitlesWelcome(titles.getWelcome());
      topicEntity.setTitlesDropdown(titles.getRegistrationDropdown());
    } else {
      nullifyTitleAttributes(topicEntity);
    }
  }

  private void nullifyTitleAttributes(TopicEntity topicEntity) {
    topicEntity.setTitlesLong(null);
    topicEntity.setTitlesShort(null);
    topicEntity.setTitlesWelcome(null);
    topicEntity.setTitlesDropdown(null);
  }

  public TopicEntity toEntity(final TopicMultilingualDTO topicDTO) {
    final TopicEntity topicEntity = new TopicEntity();
    topicEntity.setName(convertToJson(topicDTO.getName()));
    topicEntity.setSlug(topicDTO.getSlug());
    topicEntity.setStatus(TopicStatus.valueOf(topicDTO.getStatus().toUpperCase()));
    topicEntity.setDescription(convertToJson(topicDTO.getDescription()));
    topicEntity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    topicEntity.setInternalIdentifier(topicDTO.getInternalIdentifier());
    topicEntity.setFallbackAgencyId(topicDTO.getFallbackAgencyId());
    topicEntity.setFallbackUrl(topicDTO.getFallbackUrl());
    topicEntity.setWelcomeMessage(topicDTO.getWelcomeMessage());
    topicEntity.setIcon(emptyToNull(topicDTO.getIcon()));
    titlesToEntity(topicDTO, topicEntity);
    return topicEntity;
  }

  /**
   * Applies an update to a stored topic. Fields the caller did not send (null) keep their stored
   * value: the Admin form sends neither slug, titles, welcome message nor fallback fields, and
   * treating "not sent" as "clear it" silently erased them on every save (issue #195).
   */
  public TopicEntity toEntity(final TopicEntity targetEntity, final TopicMultilingualDTO topicDTO) {
    final Map<String, String> oldName = convertMapFromJson(targetEntity.getName());
    targetEntity.setName(convertToJson(topicDTO.getName()));
    targetEntity.setStatus(TopicStatus.valueOf(topicDTO.getStatus()));
    targetEntity.setDescription(convertToJson(topicDTO.getDescription()));
    targetEntity.setInternalIdentifier(topicDTO.getInternalIdentifier());
    targetEntity.setUpdateDate(LocalDateTime.now(ZoneOffset.UTC));
    setIfPresent(topicDTO.getSlug(), targetEntity::setSlug);
    setIfPresent(topicDTO.getFallbackAgencyId(), targetEntity::setFallbackAgencyId);
    setIfPresent(topicDTO.getFallbackUrl(), targetEntity::setFallbackUrl);
    setIfPresent(topicDTO.getWelcomeMessage(), targetEntity::setWelcomeMessage);
    if (topicDTO.getTitles() != null) {
      titlesToEntity(topicDTO, targetEntity);
    }
    letTitlesFollowName(targetEntity, oldName, topicDTO.getName());
    return targetEntity;
  }

  /**
   * A renamed topic must not keep showing its old name: the apps read the titles, and the topic
   * catalogue only edits the name. Per language whose name changed, a title follows the new name
   * when it only repeated the old one (or was missing). A title an admin set to something else is
   * kept. The German-only registration dropdown and welcome title follow the German name the same
   * way; a welcome sentence ("Willkommen zur Schuldnerberatung") is left alone, because replacing a
   * word inside German compounds and grammar would produce wrong text.
   */
  private static void letTitlesFollowName(
      final TopicEntity entity,
      final Map<String, String> oldName,
      final Map<String, String> newName) {
    if (newName == null) {
      return;
    }
    final Map<String, String> titlesLong =
        new HashMap<>(convertMapFromJson(entity.getTitlesLong()));
    final Map<String, String> titlesShort =
        new HashMap<>(convertMapFromJson(entity.getTitlesShort()));
    var changed = false;
    for (final var entry : newName.entrySet()) {
      final var language = entry.getKey();
      final var name = entry.getValue();
      final var previous = oldName.get(language);
      if (name == null || name.isBlank() || name.equals(previous)) {
        continue;
      }
      changed |= follow(titlesLong, language, previous, name);
      changed |= follow(titlesShort, language, previous, name);
      if (GERMAN.equals(language)) {
        if (repeatsOrMissing(entity.getTitlesDropdown(), previous)) {
          entity.setTitlesDropdown(name);
        }
        if (repeatsOrMissing(entity.getTitlesWelcome(), previous)) {
          entity.setTitlesWelcome(name);
        }
      }
    }
    if (changed) {
      entity.setTitlesLong(convertToJson(titlesLong));
      entity.setTitlesShort(convertToJson(titlesShort));
    }
  }

  private static boolean follow(
      final Map<String, String> titles,
      final String language,
      final String previous,
      final String name) {
    if (!repeatsOrMissing(titles.get(language), previous)) {
      return false;
    }
    titles.put(language, name);
    return true;
  }

  private static boolean repeatsOrMissing(final String title, final String previousName) {
    return title == null || title.isBlank() || title.equals(previousName);
  }

  private static String emptyToNull(final String value) {
    return value == null || value.isEmpty() ? null : value;
  }

  private static <T> void setIfPresent(final T value, final Consumer<T> setter) {
    if (value != null) {
      setter.accept(value);
    }
  }
}
