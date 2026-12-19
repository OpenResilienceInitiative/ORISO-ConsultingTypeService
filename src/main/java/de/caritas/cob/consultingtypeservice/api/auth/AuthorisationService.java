package de.caritas.cob.consultingtypeservice.api.auth;

import de.caritas.cob.consultingtypeservice.config.security.TaskServiceIdentity;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

/** Resolves authorisation details from the current security context. */
@Service("authorisationService")
public class AuthorisationService {
  @Autowired private TaskServiceIdentity taskIdentity;

  private static final String TENANT_ADMIN_ROLE = "tenant-admin";

  public Optional<Long> findTenantIdInAccessToken() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication instanceof JwtAuthenticationToken) {
      JwtAuthenticationToken jwtAuthenticationToken = (JwtAuthenticationToken) authentication;
      return parseTenantId(jwtAuthenticationToken.getToken().getClaims().get("tenantId"));
    }
    if (authentication != null && authentication.getPrincipal() instanceof Jwt) {
      Jwt jwt = (Jwt) authentication.getPrincipal();
      return parseTenantId(jwt.getClaims().get("tenantId"));
    }
    return Optional.empty();
  }

  /**
   * The platform administrator: tenant 0 <em>and</em> the realm role {@code tenant-admin}, as in
   * TenantService. The tenant claim alone is not enough, because other identities (for example
   * service accounts) can also carry tenant 0.
   */
  public boolean isSuperAdmin() {
    if (findJwt()
        .map(
            jwt ->
                TaskServiceIdentity.hasTaskRole(jwt)
                    || (taskIdentity != null && taskIdentity.isTaskToken(jwt)))
        .orElse(false)) {
      return false;
    }
    Optional<Long> tenantId = findTenantIdInAccessToken();
    return tenantId.isPresent() && tenantId.get().equals(0L) && hasRealmRole(TENANT_ADMIN_ROLE);
  }

  /** Technical service accounts must not acquire batch access through a second realm role. */
  public boolean canReadTenantTopicBatch() {
    return isSuperAdmin() && !hasRealmRole(UserRole.TECHNICAL.getValue());
  }

  /** The caller's own bearer token, to ask another service on the caller's behalf. */
  public Optional<String> findAccessToken() {
    return findJwt().map(Jwt::getTokenValue);
  }

  @SuppressWarnings("unchecked")
  private boolean hasRealmRole(String role) {
    return findJwt()
        .map(jwt -> jwt.getClaims().get("realm_access"))
        .filter(Map.class::isInstance)
        .map(realmAccess -> ((Map<String, Object>) realmAccess).get("roles"))
        .filter(Collection.class::isInstance)
        .map(roles -> ((Collection<Object>) roles).stream().anyMatch(role::equals))
        .orElse(false);
  }

  private Optional<Jwt> findJwt() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication instanceof JwtAuthenticationToken) {
      return Optional.of(((JwtAuthenticationToken) authentication).getToken());
    }
    if (authentication != null && authentication.getPrincipal() instanceof Jwt) {
      return Optional.of((Jwt) authentication.getPrincipal());
    }
    return Optional.empty();
  }

  private Optional<Long> parseTenantId(Object tenantIdClaim) {
    if (tenantIdClaim == null) {
      return Optional.empty();
    }
    try {
      if (tenantIdClaim instanceof Number number) {
        // Truncation or overflow could turn a malformed tenant claim into platform tenant zero.
        return Optional.of(new BigDecimal(number.toString()).longValueExact());
      }
      return Optional.of(Long.parseLong(tenantIdClaim.toString()));
    } catch (ArithmeticException | NumberFormatException exception) {
      return Optional.empty();
    }
  }
}
