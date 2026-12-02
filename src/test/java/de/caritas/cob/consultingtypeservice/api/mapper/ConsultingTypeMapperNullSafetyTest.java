package de.caritas.cob.consultingtypeservice.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import de.caritas.cob.consultingtypeservice.schemas.model.ConsultingType;
import de.caritas.cob.consultingtypeservice.schemas.model.Notifications;
import de.caritas.cob.consultingtypeservice.schemas.model.Registration;
import de.caritas.cob.consultingtypeservice.schemas.model.Roles;
import de.caritas.cob.consultingtypeservice.schemas.model.WelcomeScreen;
import org.junit.jupiter.api.Test;

/**
 * A stored consulting type that lacks a block must not take down every read. On Dev (2 Dec) one
 * consulting type without {@code urls} made GET /consultingtypes/basic answer 500 for everybody.
 */
class ConsultingTypeMapperNullSafetyTest {

  private static ConsultingType sparse() {
    ConsultingType type = new ConsultingType();
    type.setId(4);
    type.setTenantId(15);
    type.setSlug("beratung");
    type.setRegistration(new Registration());
    type.setNotifications(new Notifications());
    type.setWelcomeScreen(new WelcomeScreen());
    type.setRoles(new Roles());
    return type;
  }

  @Test
  void mapsATypeWithoutUrlsRolesOrNestedBlocksInEveryView() {
    ConsultingType type = sparse();

    assertThatCode(() -> BasicConsultingTypeMapper.mapConsultingType(type))
        .doesNotThrowAnyException();
    assertThatCode(() -> ExtendedConsultingTypeMapper.mapConsultingType(type))
        .doesNotThrowAnyException();
    assertThatCode(() -> FullConsultingTypeMapper.mapConsultingType(type))
        .doesNotThrowAnyException();
  }

  @Test
  void mapsATypeWithoutRegistrationAndRoles() {
    ConsultingType type = sparse();
    type.setRegistration(null);
    type.setRoles(null);
    type.setNotifications(null);

    var full = FullConsultingTypeMapper.mapConsultingType(type);

    assertThat(full.getId()).isEqualTo(4);
    assertThat(full.getUrls()).isNull();
    assertThat(full.getRegistration()).isNull();
    assertThat(full.getRoles()).isNull();
  }
}
