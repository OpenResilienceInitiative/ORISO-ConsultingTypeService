package de.caritas.cob.consultingtypeservice.config;

import de.caritas.cob.consultingtypeservice.api.auth.RoleAuthorizationAuthorityMapper;
import de.caritas.cob.consultingtypeservice.config.security.TaskServiceIdentity;
import de.caritas.cob.consultingtypeservice.filter.HttpTenantFilter;
import de.caritas.cob.consultingtypeservice.filter.StatelessCsrfFilter;
import jakarta.annotation.Nullable;
import jakarta.servlet.DispatcherType;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;

/** Provides the Security configuration. */
@Configuration
@EnableMethodSecurity(prePostEnabled = true)
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
  @Autowired private TaskServiceIdentity taskServiceIdentity;

  public static final String[] WHITE_LIST =
      new String[] {
        "/consultingtypes/docs",
        "/consultingtypes/docs/**",
        "/v2/api-docs",
        "/configuration/ui",
        "/swagger-resources/**",
        "/configuration/security",
        "/swagger-ui.html",
        "/webjars/**",
        "/actuator/health",
        "/actuator/health/**"
      };

  // Match integer path parameters without opening a future sibling route such as /topic/export.
  private static final String ID = "{id:[+-]?[0-9]+}";

  private static final String[] PUBLIC_READS = {
    "/actuator/info",
    "/settings",
    "/topic/public",
    "/topic/public/icons/{fileName:.+}",
    "/topic-groups",
    "/consultingtypes/basic",
    "/consultingtypes/" + ID + "/basic",
    "/consultingtypes/" + ID + "/extended",
    "/consultingtypes/" + ID + "/full",
    "/consultingtypes/byslug/{slug}/full",
    "/consultingtypes/bytenant/" + ID + "/full",
    "/consultingtypes/groups",
    // Both legacy HAL operations expose public consulting type data.
    "/consultingtypeadmin",
    "/consultingtypeadmin/consultingtypes"
  };

  private static final String[] AUTHENTICATED_READS = {
    "/topic",
    "/topic/" + ID,
    "/topic/batch/tenants",
    "/topicadmin",
    "/topicadmin/" + ID,
    "/topicadmin/catalogue",
    "/settingsadmin/smtp-sync-status",
    "/settingsadmin/smtp-credentials"
  };

  private final JwtGrantedAuthoritiesConverter jwtGrantedAuthoritiesConverter =
      new JwtGrantedAuthoritiesConverter();

  @Value("${csrf.cookie.property}")
  private String csrfCookieProperty;

  @Value("${csrf.header.property}")
  private String csrfHeaderProperty;

  @Value("${multitenancy.enabled}")
  private boolean multitenancy;

  @Value("${keycloak.principal-attribute:preferred_username}")
  private String principalAttribute;

  @Nullable private final HttpTenantFilter tenantFilter;

  @Bean
  public SecurityFilterChain filterChain(
      HttpSecurity http, Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter)
      throws Exception {
    var httpSecurity =
        http.csrf(csrf -> csrf.disable())
            .addFilterBefore(
                new StatelessCsrfFilter(csrfCookieProperty, csrfHeaderProperty), CsrfFilter.class);

    httpSecurity = enableTenantFilterIfMultitenancyEnabled(httpSecurity);

    httpSecurity
        // This stateless bearer API has no local session or browser logout endpoint.
        .logout(logout -> logout.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize -> {
              // Preserve the original HTTP status on internal error dispatches.
              authorize.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
              for (HttpMethod read : List.of(HttpMethod.GET, HttpMethod.HEAD)) {
                authorize.requestMatchers(read, WHITE_LIST).permitAll();
                authorize.requestMatchers(read, PUBLIC_READS).permitAll();
                authorize.requestMatchers(read, AUTHENTICATED_READS).authenticated();
              }
              // Method security still enforces the specific role or task identity.
              authorize
                  .requestMatchers(
                      HttpMethod.POST,
                      "/consultingtypes",
                      "/topicadmin",
                      "/settingsadmin/smtp-sync-acknowledgement")
                  .authenticated()
                  .requestMatchers(HttpMethod.PATCH, "/consultingtypes/" + ID, "/settingsadmin")
                  .authenticated()
                  .requestMatchers(HttpMethod.PUT, "/topicadmin/" + ID, "/topicadmin/catalogue")
                  .authenticated()
                  .anyRequest()
                  .denyAll();
            })
        .oauth2ResourceServer(
            oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
        .headers(
            headers ->
                headers.contentSecurityPolicy(csp -> csp.policyDirectives("script-src 'self'")));

    return httpSecurity.build();
  }

  @Bean
  public Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter(
      RoleAuthorizationAuthorityMapper authorityMapper) {
    return jwt -> {
      Collection<GrantedAuthority> authorities = grantedAuthorities(jwt, authorityMapper);
      return new JwtAuthenticationToken(jwt, authorities, principalName(jwt));
    };
  }

  private HttpSecurity enableTenantFilterIfMultitenancyEnabled(HttpSecurity httpSecurity)
      throws Exception {
    if (multitenancy && tenantFilter != null) {
      httpSecurity.addFilterAfter(tenantFilter, BearerTokenAuthenticationFilter.class);
    }
    return httpSecurity;
  }

  private Collection<GrantedAuthority> grantedAuthorities(
      Jwt jwt, RoleAuthorizationAuthorityMapper authorityMapper) {
    if (TaskServiceIdentity.hasTaskRole(jwt)
        || (taskServiceIdentity != null && taskServiceIdentity.isTaskToken(jwt))) {
      return List.of();
    }
    var authorities = new HashSet<GrantedAuthority>();
    Collection<GrantedAuthority> jwtAuthorities = jwtGrantedAuthoritiesConverter.convert(jwt);
    if (jwtAuthorities != null) {
      authorities.addAll(jwtAuthorities);
    }

    Set<GrantedAuthority> roleAuthorities =
        extractKeycloakRoles(jwt).stream()
            .map(SimpleGrantedAuthority::new)
            .collect(Collectors.toSet());
    authorities.addAll(authorityMapper.mapAuthorities(roleAuthorities));
    return authorities;
  }

  /**
   * Realm roles only. Client roles in {@code resource_access} belong to other clients (for example
   * realm-management) and are not role grants for this service; the realm defines no client for
   * this service either.
   */
  @SuppressWarnings("unchecked")
  private Set<String> extractKeycloakRoles(Jwt jwt) {
    var roles = new HashSet<String>();
    Object realmAccess = jwt.getClaims().get("realm_access");
    if (realmAccess instanceof Map) {
      addRoles(roles, ((Map<String, Object>) realmAccess).get("roles"));
    }
    return roles;
  }

  private void addRoles(Set<String> roles, Object rolesClaim) {
    if (rolesClaim instanceof Collection) {
      Collection<?> roleCollection = (Collection<?>) rolesClaim;
      roleCollection.stream().filter(Objects::nonNull).map(Object::toString).forEach(roles::add);
    }
  }

  private String principalName(Jwt jwt) {
    String principal = jwt.getClaimAsString(principalAttribute);
    return principal == null ? jwt.getSubject() : principal;
  }
}
