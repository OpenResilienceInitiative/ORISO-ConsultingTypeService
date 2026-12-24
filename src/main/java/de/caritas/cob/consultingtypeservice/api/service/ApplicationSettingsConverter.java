package de.caritas.cob.consultingtypeservice.api.service;

import com.google.common.collect.Maps;
import de.caritas.cob.consultingtypeservice.api.model.ApplicationSettingsDTO;
import de.caritas.cob.consultingtypeservice.api.model.ApplicationSettingsEntity;
import de.caritas.cob.consultingtypeservice.api.model.FeatureToggleDTO;
import de.caritas.cob.consultingtypeservice.api.model.SettingDTO;
import de.caritas.cob.consultingtypeservice.schemas.model.CallKeyRotation;
import de.caritas.cob.consultingtypeservice.schemas.model.CallKeyRotationJoinLimit;
import de.caritas.cob.consultingtypeservice.schemas.model.ChatComposerDisabledFormats;
import de.caritas.cob.consultingtypeservice.schemas.model.ChatMessageCollapseThreshold;
import de.caritas.cob.consultingtypeservice.schemas.model.ChatMessageMaxWidthDesktop;
import de.caritas.cob.consultingtypeservice.schemas.model.FurtherCounsellingPostcodeMode;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalFeatureSystemNotificationEmailsEnabled;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpEmailThemeColor;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpEnabled;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpFrom;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpHost;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpPort;
import de.caritas.cob.consultingtypeservice.schemas.model.GlobalSmtpSecure;
import de.caritas.cob.consultingtypeservice.schemas.model.LiveChatFreeChoiceEnabled;
import de.caritas.cob.consultingtypeservice.schemas.model.OneTopicPerAgencyEnabled;
import de.caritas.cob.consultingtypeservice.schemas.model.SupportEmail;
import de.caritas.cob.consultingtypeservice.schemas.model.TopicDuplicateMode;
import java.lang.reflect.Field;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;

@Component
@Slf4j
public class ApplicationSettingsConverter {

  private final ReleaseToggleOverrides releaseToggleOverrides;

  public ApplicationSettingsConverter() {
    this(ReleaseToggleOverrides.none());
  }

  @Autowired
  public ApplicationSettingsConverter(ReleaseToggleOverrides releaseToggleOverrides) {
    this.releaseToggleOverrides = releaseToggleOverrides;
  }

  public ApplicationSettingsDTO toDTO(ApplicationSettingsEntity applicationSettings) {
    var settingsDTO =
        new ApplicationSettingsDTO()
            .multitenancyWithSingleDomainEnabled(
                toFeatureToggleDTO(applicationSettings.getMultitenancyWithSingleDomainEnabled()))
            .multitenancyEnabled(toFeatureToggleDTO(applicationSettings.getMultitenancyEnabled()))
            .enableWalkthrough(toFeatureToggleDTO(applicationSettings.getEnableWalkthrough()))
            .disableVideoAppointments(
                toFeatureToggleDTO(applicationSettings.getDisableVideoAppointments()))
            .useTenantService(toFeatureToggleDTO(applicationSettings.getUseTenantService()))
            .useConsultingTypesForAgencies(
                toFeatureToggleDTO(applicationSettings.getUseConsultingTypesForAgencies()))
            .mainTenantSubdomainForSingleDomainMultitenancy(
                toSettingDTO(
                    applicationSettings.getMainTenantSubdomainForSingleDomainMultitenancy()))
            .useOverviewPage(toFeatureToggleDTO(applicationSettings.getUseOverviewPage()))
            .calcomUrl(toSettingDTO(applicationSettings.getCalcomUrl()))
            .budibaseAuthClientId(toSettingDTO(applicationSettings.getBudibaseAuthClientId()))
            .budibaseUrl(toSettingDTO(applicationSettings.getBudibaseUrl()))
            .calendarAppUrl(toSettingDTO(applicationSettings.getCalendarAppUrl()))
            .legalContentChangesBySingleTenantAdminsAllowed(
                toFeatureToggleDTO(
                    applicationSettings.getLegalContentChangesBySingleTenantAdminsAllowed()))
            .documentationEnabled(toFeatureToggleDTO(applicationSettings.getDocumentationEnabled()))
            .globalFeatureSystemNotificationEmailsEnabled(
                toFeatureToggleDTO(
                    applicationSettings.getGlobalFeatureSystemNotificationEmailsEnabled() != null
                        ? applicationSettings.getGlobalFeatureSystemNotificationEmailsEnabled()
                        : new GlobalFeatureSystemNotificationEmailsEnabled()
                            .withValue(false)
                            .withReadOnly(false)))
            .oneTopicPerAgencyEnabled(
                toFeatureToggleDTO(
                    applicationSettings.getOneTopicPerAgencyEnabled() != null
                        ? applicationSettings.getOneTopicPerAgencyEnabled()
                        : new OneTopicPerAgencyEnabled().withValue(false).withReadOnly(false)))
            .liveChatFreeChoiceEnabled(
                toFeatureToggleDTO(
                    applicationSettings.getLiveChatFreeChoiceEnabled() != null
                        ? applicationSettings.getLiveChatFreeChoiceEnabled()
                        : defaultLiveChatFreeChoiceEnabled()))
            .furtherCounsellingPostcodeMode(
                toSettingDTO(
                    applicationSettings.getFurtherCounsellingPostcodeMode() != null
                        ? applicationSettings.getFurtherCounsellingPostcodeMode()
                        : defaultFurtherCounsellingPostcodeMode()))
            .topicDuplicateMode(
                toSettingDTO(
                    applicationSettings.getTopicDuplicateMode() != null
                        ? applicationSettings.getTopicDuplicateMode()
                        : defaultTopicDuplicateMode()))
            .callKeyRotation(
                toSettingDTO(
                    applicationSettings.getCallKeyRotation() != null
                        ? applicationSettings.getCallKeyRotation()
                        : defaultCallKeyRotation()))
            .callKeyRotationJoinLimit(
                toSettingDTO(
                    applicationSettings.getCallKeyRotationJoinLimit() != null
                        ? applicationSettings.getCallKeyRotationJoinLimit()
                        : defaultCallKeyRotationJoinLimit()))
            .supportEmail(
                toSettingDTO(
                    applicationSettings.getSupportEmail() != null
                        ? applicationSettings.getSupportEmail()
                        : defaultSupportEmail()))
            .chatComposerDisabledFormats(
                toSettingDTO(
                    applicationSettings.getChatComposerDisabledFormats() != null
                        ? applicationSettings.getChatComposerDisabledFormats()
                        : defaultChatComposerDisabledFormats()))
            .chatMessageMaxWidthDesktop(
                toSettingDTO(
                    applicationSettings.getChatMessageMaxWidthDesktop() != null
                        ? applicationSettings.getChatMessageMaxWidthDesktop()
                        : defaultChatMessageMaxWidthDesktop()))
            .chatMessageCollapseThreshold(
                toSettingDTO(
                    applicationSettings.getChatMessageCollapseThreshold() != null
                        ? applicationSettings.getChatMessageCollapseThreshold()
                        : defaultChatMessageCollapseThreshold()))
            .globalSmtpEnabled(
                toFeatureToggleDTO(
                    applicationSettings.getGlobalSmtpEnabled() != null
                        ? applicationSettings.getGlobalSmtpEnabled()
                        : new GlobalSmtpEnabled().withValue(false).withReadOnly(false)))
            .globalSmtpHost(
                toSettingDTO(
                    applicationSettings.getGlobalSmtpHost() != null
                        ? applicationSettings.getGlobalSmtpHost()
                        : new GlobalSmtpHost().withValue("").withReadOnly(false)))
            .globalSmtpPort(
                toSettingDTO(
                    applicationSettings.getGlobalSmtpPort() != null
                        ? applicationSettings.getGlobalSmtpPort()
                        : new GlobalSmtpPort().withValue("587").withReadOnly(false)))
            .globalSmtpSecure(
                toFeatureToggleDTO(
                    applicationSettings.getGlobalSmtpSecure() != null
                        ? applicationSettings.getGlobalSmtpSecure()
                        : new GlobalSmtpSecure().withValue(false).withReadOnly(false)))
            .globalSmtpFrom(
                toSettingDTO(
                    applicationSettings.getGlobalSmtpFrom() != null
                        ? applicationSettings.getGlobalSmtpFrom()
                        : new GlobalSmtpFrom().withValue("").withReadOnly(false)))
            .globalSmtpEmailThemeColor(
                toSettingDTO(
                    applicationSettings.getGlobalSmtpEmailThemeColor() != null
                        ? applicationSettings.getGlobalSmtpEmailThemeColor()
                        : new GlobalSmtpEmailThemeColor().withValue("#0f3b8f").withReadOnly(false)))
            .releaseToggles(Maps.newHashMap());

    settingsDTO.getReleaseToggles().putAll(applicationSettings.getReleaseToggles());
    releaseToggleOverrides.applyTo(settingsDTO.getReleaseToggles());
    return settingsDTO;
  }

  public static final String DEFAULT_FURTHER_COUNSELLING_POSTCODE_MODE = "SMART";
  public static final String DEFAULT_TOPIC_DUPLICATE_MODE = "INFORM_EXISTING_COUNSELLOR_ONCE";

  public static FurtherCounsellingPostcodeMode defaultFurtherCounsellingPostcodeMode() {
    return new FurtherCounsellingPostcodeMode()
        .withValue(DEFAULT_FURTHER_COUNSELLING_POSTCODE_MODE)
        .withReadOnly(false);
  }

  /** ORISO-Admin#1497: strict live-chat queue order unless the platform admin opts out. */
  public static LiveChatFreeChoiceEnabled defaultLiveChatFreeChoiceEnabled() {
    return new LiveChatFreeChoiceEnabled().withValue(false).withReadOnly(false);
  }

  public static CallKeyRotation defaultCallKeyRotation() {
    return new CallKeyRotation().withValue("LEAVE").withReadOnly(false);
  }

  public static CallKeyRotationJoinLimit defaultCallKeyRotationJoinLimit() {
    return new CallKeyRotationJoinLimit().withValue("10").withReadOnly(false);
  }

  public static SupportEmail defaultSupportEmail() {
    return new SupportEmail().withValue("").withReadOnly(false);
  }

  public static ChatComposerDisabledFormats defaultChatComposerDisabledFormats() {
    return new ChatComposerDisabledFormats().withValue("").withReadOnly(false);
  }

  public static ChatMessageMaxWidthDesktop defaultChatMessageMaxWidthDesktop() {
    return new ChatMessageMaxWidthDesktop()
        .withValue(ChatMessageSettings.DEFAULT_MAX_WIDTH_DESKTOP)
        .withReadOnly(false);
  }

  public static ChatMessageCollapseThreshold defaultChatMessageCollapseThreshold() {
    return new ChatMessageCollapseThreshold()
        .withValue(ChatMessageSettings.DEFAULT_COLLAPSE_THRESHOLD)
        .withReadOnly(false);
  }

  public static TopicDuplicateMode defaultTopicDuplicateMode() {
    return new TopicDuplicateMode().withValue(DEFAULT_TOPIC_DUPLICATE_MODE).withReadOnly(false);
  }

  private SettingDTO toSettingDTO(Object setting) {
    if (setting == null) {
      return null;
    }
    Boolean readOnly = getFieldValue(setting, "readOnly", Boolean.class);
    String value = getFieldValue(setting, "value", String.class);
    return new SettingDTO().readOnly(readOnly).value(value);
  }

  private FeatureToggleDTO toFeatureToggleDTO(Object setting) {
    if (setting == null) {
      return null;
    }
    Boolean readOnly = getFieldValue(setting, "readOnly", Boolean.class);
    Boolean value = getFieldValue(setting, "value", Boolean.class);
    return new FeatureToggleDTO().readOnly(readOnly).value(value);
  }

  private <T> T getFieldValue(Object object, String fieldName, Class<T> fieldType) {
    Field field = ReflectionUtils.findField(object.getClass(), fieldName, fieldType);
    if (field != null) {
      ReflectionUtils.makeAccessible(field);
      return (T) ReflectionUtils.getField(field, object);
    } else {
      log.warn("Field value on object {} not found {} ", object, fieldName);
      return null;
    }
  }
}
