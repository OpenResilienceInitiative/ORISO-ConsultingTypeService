package de.caritas.cob.consultingtypeservice.api.service;

import de.caritas.cob.consultingtypeservice.api.auth.AuthenticatedUser;
import de.caritas.cob.consultingtypeservice.api.auth.Authority.AuthorityValue;
import de.caritas.cob.consultingtypeservice.api.auth.ConsultingTypeAccessGuard;
import de.caritas.cob.consultingtypeservice.api.consultingtypes.ConsultingTypeConverter;
import de.caritas.cob.consultingtypeservice.api.consultingtypes.ConsultingTypeRepositoryService;
import de.caritas.cob.consultingtypeservice.api.exception.httpresponses.BadRequestException;
import de.caritas.cob.consultingtypeservice.api.exception.httpresponses.ConflictException;
import de.caritas.cob.consultingtypeservice.api.exception.httpresponses.InternalServerErrorException;
import de.caritas.cob.consultingtypeservice.api.mapper.BasicConsultingTypeMapper;
import de.caritas.cob.consultingtypeservice.api.mapper.ConsultingTypeMapper;
import de.caritas.cob.consultingtypeservice.api.mapper.ExtendedConsultingTypeMapper;
import de.caritas.cob.consultingtypeservice.api.mapper.FullConsultingTypeMapper;
import de.caritas.cob.consultingtypeservice.api.model.BasicConsultingTypeResponseDTO;
import de.caritas.cob.consultingtypeservice.api.model.ConsultingTypeDTO;
import de.caritas.cob.consultingtypeservice.api.model.ConsultingTypeEntity;
import de.caritas.cob.consultingtypeservice.api.model.ConsultingTypePatchDTO;
import de.caritas.cob.consultingtypeservice.api.model.ExtendedConsultingTypeResponseDTO;
import de.caritas.cob.consultingtypeservice.api.model.FullConsultingTypeResponseDTO;
import de.caritas.cob.consultingtypeservice.schemas.model.ConsultingType;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

/** Service for consulting type operations. */
@Service
@RequiredArgsConstructor
public class ConsultingTypeService {

  private final @NonNull ConsultingTypeRepositoryService consultingTypeRepositoryService;
  private final @NonNull ConsultingTypeConverter consultingTypeConverter;

  private final @NonNull AuthenticatedUser authenticatedUser;
  private final @NonNull ConsultingTypeAccessGuard accessGuard;

  @Value("${feature.multitenancy.with.single.domain.enabled}")
  private boolean multitenancyWithSingleDomainEnabled;

  /**
   * Fetch a list of all consulting types with basic properties.
   *
   * @return a {@link List} of {@link BasicConsultingTypeResponseDTO} instances
   */
  public List<BasicConsultingTypeResponseDTO> fetchBasicConsultingTypesList() {

    return consultingTypeRepositoryService.getListOfConsultingTypes().stream()
        .map(
            c ->
                ConsultingTypeMapper.mapConsultingType(
                    c, BasicConsultingTypeMapper::mapConsultingType))
        .collect(Collectors.toList());
  }

  /**
   * Fetch a consulting type with all properties by id.
   *
   * @param consultingTypeId the consulting type id
   * @return a {@link FullConsultingTypeResponseDTO} instance
   */
  public FullConsultingTypeResponseDTO fetchFullConsultingTypeSettingsById(
      Integer consultingTypeId) {
    return ConsultingTypeMapper.mapConsultingType(
        consultingTypeRepositoryService.getConsultingTypeById(consultingTypeId),
        FullConsultingTypeMapper::mapConsultingType);
  }

  /**
   * Fetch a consulting type with all properties by slug.
   *
   * @param slug the consulting type slug
   * @return a {@link FullConsultingTypeResponseDTO} instance
   */
  public FullConsultingTypeResponseDTO fetchFullConsultingTypeSettingsBySlug(String slug) {
    return ConsultingTypeMapper.mapConsultingType(
        consultingTypeRepositoryService.getConsultingTypeBySlug(slug),
        FullConsultingTypeMapper::mapConsultingType);
  }

  public Optional<FullConsultingTypeResponseDTO> fetchFullConsultingTypeSettingsByTenantId(
      Integer tenantId) {
    ConsultingType consultingTypeByTenantId =
        consultingTypeRepositoryService.getConsultingTypeByTenantId(tenantId);
    if (consultingTypeByTenantId != null) {
      return Optional.of(
          ConsultingTypeMapper.mapConsultingType(
              consultingTypeByTenantId, FullConsultingTypeMapper::mapConsultingType));
    } else {
      return Optional.empty();
    }
  }

  /**
   * Fetch a consulting type with extended set of properties by id.
   *
   * @param consultingTypeId the consulting type id
   * @return a {@link FullConsultingTypeResponseDTO} instance
   */
  public ExtendedConsultingTypeResponseDTO fetchExtendedConsultingTypeSettingsById(
      Integer consultingTypeId) {
    return ConsultingTypeMapper.mapConsultingType(
        consultingTypeRepositoryService.getConsultingTypeById(consultingTypeId),
        ExtendedConsultingTypeMapper::mapConsultingType);
  }

  /**
   * Fetch a consulting type with basic set of properties by id.
   *
   * @param consultingTypeId the consulting type id
   * @return a {@link BasicConsultingTypeResponseDTO} instance
   */
  public BasicConsultingTypeResponseDTO fetchBasicConsultingTypeSettingsById(
      Integer consultingTypeId) {
    return ConsultingTypeMapper.mapConsultingType(
        consultingTypeRepositoryService.getConsultingTypeById(consultingTypeId),
        BasicConsultingTypeMapper::mapConsultingType);
  }

  /**
   * Creates the first (default) consulting type of a tenant. This is the path of the service
   * identity during tenant creation (ORISO-Helm#367): it needs a target tenant and refuses a tenant
   * that already has a consulting type, so it can never add to or change an existing setup.
   */
  public FullConsultingTypeResponseDTO createInitialConsultingTypeForTenant(
      final ConsultingTypeDTO consultingTypeDTO) {
    Integer tenantId = consultingTypeDTO.getTenantId();
    if (tenantId == null || tenantId < 1) {
      throw new BadRequestException("A tenant is required to create its default consulting type");
    }
    if (consultingTypeRepositoryService.hasConsultingTypesForTenant(tenantId)) {
      throw new ConflictException(
          String.format("Tenant %s already has a consulting type", tenantId));
    }
    return createConsultingType(consultingTypeDTO);
  }

  public FullConsultingTypeResponseDTO createConsultingType(
      final ConsultingTypeDTO consultingTypeDTO) {
    assertComplete(consultingTypeDTO);
    ConsultingType consultingType = consultingTypeConverter.convert(consultingTypeDTO);
    consultingType.setId(consultingTypeRepositoryService.getNextId());
    final Optional<ConsultingTypeEntity> createdConsultingType =
        consultingTypeRepositoryService.addConsultingType(consultingType);
    if (createdConsultingType.isPresent()) {
      return ConsultingTypeMapper.mapConsultingType(
          createdConsultingType.get(), FullConsultingTypeMapper::mapConsultingType);
    } else {
      throw new InternalServerErrorException(
          String.format(
              "Could not create a new consulting type with slug %s", consultingTypeDTO.getSlug()));
    }
  }

  /**
   * Refuses a payload the schema marks incomplete before anything is stored. Create used to store
   * first and map afterwards, so a payload without {@code urls} answered 500 and its stored copy
   * broke every later read.
   */
  private static void assertComplete(ConsultingTypeDTO consultingTypeDTO) {
    List<String> missing = new java.util.ArrayList<>();
    if (consultingTypeDTO.getSlug() == null || consultingTypeDTO.getSlug().isBlank()) {
      missing.add("slug");
    }
    if (consultingTypeDTO.getRegistration() == null) {
      missing.add("registration");
    }
    if (consultingTypeDTO.getUrls() == null) {
      missing.add("urls");
    }
    var roles = consultingTypeDTO.getRoles();
    if (roles == null
        || roles.getConsultant() == null
        || roles.getConsultant().getRoleNames() == null
        || roles.getConsultant().getRoleNames().isEmpty()) {
      missing.add("roles.consultant");
    }
    if (!missing.isEmpty()) {
      throw new BadRequestException(
          "A consulting type needs " + String.join(", ", missing) + " before it can be created");
    }
  }

  public FullConsultingTypeResponseDTO updateConsultingType(
      Integer consultingTypeId, ConsultingTypePatchDTO consultingTypePatchDTO) {

    ConsultingType consultingType =
        consultingTypeRepositoryService.getConsultingTypeById(consultingTypeId);

    accessGuard.assertMayPatch(consultingTypeId, consultingType);

    if (hasOnlyLimitedPatchPriviliges()) {
      assertChangesAreAllowedForUsersWithLimitedPatchPermission(
          consultingTypePatchDTO, consultingType);
    }

    accessGuard.assertEditingNotLocked(consultingType, consultingTypePatchDTO);

    consultingType = consultingTypeConverter.convert(consultingType, consultingTypePatchDTO);
    var updated = consultingTypeRepositoryService.update(consultingType);
    return ConsultingTypeMapper.mapConsultingType(
        updated, FullConsultingTypeMapper::mapConsultingType);
  }

  void assertChangesAreAllowedForUsersWithLimitedPatchPermission(
      ConsultingTypePatchDTO consultingTypePatchDTO, ConsultingType consultingType) {

    if (multitenancyWithSingleDomainEnabled
        && isChanged(
            consultingTypePatchDTO.getLanguageFormal(), consultingType.getLanguageFormal())) {
      throw new AccessDeniedException("Not allowed to change language formal");
    }

    if (isChanged(
        consultingTypePatchDTO.getIsVideoCallAllowed(), consultingType.getIsVideoCallAllowed())) {
      throw new AccessDeniedException("Not allowed to change vide call settings");
    }
  }

  private boolean isChanged(Boolean inputSettings, boolean existingSettingsToCompare) {
    return nullAsFalse(inputSettings) != existingSettingsToCompare;
  }

  boolean nullAsFalse(Boolean value) {
    return value != null && value;
  }

  private boolean hasOnlyLimitedPatchPriviliges() {
    return authenticatedUser
            .getGrantedAuthorities()
            .contains(AuthorityValue.LIMITED_PATCH_CONSULTING_TYPE)
        && !authenticatedUser
            .getGrantedAuthorities()
            .contains(AuthorityValue.PATCH_CONSULTING_TYPE);
  }
}
