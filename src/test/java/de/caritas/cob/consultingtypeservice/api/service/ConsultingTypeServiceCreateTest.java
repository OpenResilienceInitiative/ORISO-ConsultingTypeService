package de.caritas.cob.consultingtypeservice.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.caritas.cob.consultingtypeservice.api.auth.AuthenticatedUser;
import de.caritas.cob.consultingtypeservice.api.auth.ConsultingTypeAccessGuard;
import de.caritas.cob.consultingtypeservice.api.consultingtypes.ConsultingTypeConverter;
import de.caritas.cob.consultingtypeservice.api.consultingtypes.ConsultingTypeRepositoryService;
import de.caritas.cob.consultingtypeservice.api.consultingtypes.roles.Consultant;
import de.caritas.cob.consultingtypeservice.api.exception.httpresponses.BadRequestException;
import de.caritas.cob.consultingtypeservice.api.model.ConsultingTypeDTO;
import de.caritas.cob.consultingtypeservice.api.model.ConsultingTypeEntity;
import de.caritas.cob.consultingtypeservice.api.model.NotificationsDTO;
import de.caritas.cob.consultingtypeservice.api.model.RegistrationDTO;
import de.caritas.cob.consultingtypeservice.api.model.RequiredComponentsDTO;
import de.caritas.cob.consultingtypeservice.api.model.RolesDTO;
import de.caritas.cob.consultingtypeservice.api.model.UrlsDTO;
import de.caritas.cob.consultingtypeservice.api.model.WelcomeScreenDTO;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;

/**
 * Create used to store the consulting type first and map the response afterwards, so a payload
 * without {@code urls} was stored, answered 500 and broke every later read (Dev, 2 Dec). An
 * incomplete payload is now refused with 400 before anything is stored.
 */
@ExtendWith(MockitoExtension.class)
class ConsultingTypeServiceCreateTest {

  @Mock ConsultingTypeRepositoryService repositoryService;
  @Mock AuthenticatedUser authenticatedUser;
  @Mock ConsultingTypeAccessGuard accessGuard;

  ConsultingTypeService service;

  @BeforeEach
  void setUp() {
    service =
        new ConsultingTypeService(
            repositoryService, new ConsultingTypeConverter(), authenticatedUser, accessGuard);
  }

  private static ConsultingTypeDTO complete() {
    Consultant consultant = new Consultant();
    consultant.addRoleNames("defaultRole", List.of("consultant"));
    return new ConsultingTypeDTO()
        .tenantId(15)
        .slug("beratung")
        .registration(new RegistrationDTO())
        .urls(new UrlsDTO())
        .roles(new RolesDTO().consultant(consultant));
  }

  private void storesWhatItGets() {
    when(repositoryService.getNextId()).thenReturn(4);
    when(repositoryService.addConsultingType(any()))
        .thenAnswer(
            call -> {
              ConsultingTypeEntity entity = new ConsultingTypeEntity();
              BeanUtils.copyProperties(call.getArgument(0), entity);
              return Optional.of(entity);
            });
  }

  @Test
  void createsACompleteConsultingType() {
    storesWhatItGets();

    var created = service.createConsultingType(complete());

    assertThat(created.getId()).isEqualTo(4);
    assertThat(created.getUrls()).isNotNull();
  }

  @Test
  void refusesAPayloadWithoutUrlsAndStoresNothing() {
    assertRefused(complete().urls(null), "urls");
  }

  @Test
  void refusesAPayloadWithoutRegistrationAndStoresNothing() {
    assertRefused(complete().registration(null), "registration");
  }

  @Test
  void refusesAPayloadWithoutConsultantRolesAndStoresNothing() {
    assertRefused(complete().roles(null), "roles.consultant");
    assertRefused(complete().roles(new RolesDTO()), "roles.consultant");
    assertRefused(
        complete().roles(new RolesDTO().consultant(new Consultant())), "roles.consultant");
  }

  @Test
  void refusesAPayloadWithoutSlugAndStoresNothing() {
    assertRefused(complete().slug(" "), "slug");
  }

  @Test
  void acceptsOptionalBlocksThatAreSentWithoutTheirNestedParts() {
    storesWhatItGets();
    ConsultingTypeDTO dto =
        complete()
            .notifications(new NotificationsDTO())
            .welcomeScreen(new WelcomeScreenDTO())
            .requiredComponents(new RequiredComponentsDTO());

    assertThatCode(() -> service.createConsultingType(dto)).doesNotThrowAnyException();
  }

  private void assertRefused(ConsultingTypeDTO dto, String field) {
    assertThatThrownBy(() -> service.createConsultingType(dto))
        .isInstanceOf(BadRequestException.class)
        .hasMessageContaining(field);
    verify(repositoryService, never()).addConsultingType(any());
  }
}
