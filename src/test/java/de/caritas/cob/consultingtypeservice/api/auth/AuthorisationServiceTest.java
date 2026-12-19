package de.caritas.cob.consultingtypeservice.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import de.caritas.cob.consultingtypeservice.api.controller.AuthenticationMockBuilder;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class AuthorisationServiceTest {

  private final AuthorisationService authorisationService = new AuthorisationService();

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void isSuperAdmin_Should_ReturnTrue_When_TenantIdIsZero() {
    var authentication =
        new AuthenticationMockBuilder().withUserRole("tenant-admin").withTenantId("0").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.isSuperAdmin()).isTrue();
    assertThat(authorisationService.findTenantIdInAccessToken()).contains(0L);
  }

  @Test
  void isSuperAdmin_Should_ReturnFalse_When_TenantIdIsNotZero() {
    var authentication =
        new AuthenticationMockBuilder().withUserRole("tenant-admin").withTenantId("1").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.isSuperAdmin()).isFalse();
    assertThat(authorisationService.findTenantIdInAccessToken()).contains(1L);
  }

  @Test
  void isSuperAdmin_Should_ReturnFalse_When_TenantIdIsMissing() {
    var authentication = new AuthenticationMockBuilder().withUserRole("tenant-admin").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.isSuperAdmin()).isFalse();
    assertThat(authorisationService.findTenantIdInAccessToken()).isEmpty();
  }

  @Test
  void isSuperAdmin_Should_ReturnFalse_When_TenantIdIsZeroButTenantAdminRoleIsMissing() {
    var authentication =
        new AuthenticationMockBuilder().withUserRole("topic-admin").withTenantId("0").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.isSuperAdmin()).isFalse();
  }

  @Test
  void isSuperAdmin_Should_ReturnFalse_When_TenantIdIsZeroForTheTechnicalUser() {
    var authentication =
        new AuthenticationMockBuilder().withUserRole("technical").withTenantId("0").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.isSuperAdmin()).isFalse();
  }

  @Test
  void numericTenantIdsMustFitInALongWithoutRoundingOrWrapping() {
    for (Number claim :
        List.of(new BigInteger("18446744073709551616"), new BigDecimal("0.1"), -0.5D)) {
      authenticateAdmin(claim);
      assertThat(authorisationService.findTenantIdInAccessToken())
          .as("tenantId %s", claim)
          .isEmpty();
      assertThat(authorisationService.isSuperAdmin()).isFalse();
    }
  }

  @Test
  void integralNumericClaimsRemainValid() {
    for (Number claim : List.of(1, 1L, new BigDecimal("1.0"), BigInteger.ONE)) {
      authenticateAdmin(claim);
      assertThat(authorisationService.findTenantIdInAccessToken())
          .as("tenantId %s", claim)
          .contains(1L);
    }
  }

  private static void authenticateAdmin(Number tenantId) {
    var token =
        Jwt.withTokenValue("test")
            .header("alg", "none")
            .claim("tenantId", tenantId)
            .claim("realm_access", Map.of("roles", List.of("tenant-admin")))
            .build();
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(token, List.of()));
  }

  @Test
  void isSuperAdmin_Should_ReturnFalse_When_NoAuthenticationIsPresent() {
    assertThat(authorisationService.isSuperAdmin()).isFalse();
  }

  @Test
  void findAccessToken_Should_ReturnTheCallersToken() {
    var authentication =
        new AuthenticationMockBuilder().withUserRole("tenant-admin").withTenantId("1").build();
    SecurityContextHolder.getContext().setAuthentication(authentication);

    assertThat(authorisationService.findAccessToken()).contains("token");
  }

  @Test
  void findAccessToken_Should_BeEmpty_When_NoAuthenticationIsPresent() {
    assertThat(authorisationService.findAccessToken()).isEmpty();
  }
}
