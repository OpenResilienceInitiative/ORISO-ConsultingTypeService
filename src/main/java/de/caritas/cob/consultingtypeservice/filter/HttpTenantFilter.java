package de.caritas.cob.consultingtypeservice.filter;

import de.caritas.cob.consultingtypeservice.api.tenant.TenantContext;
import de.caritas.cob.consultingtypeservice.api.tenant.TenantResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Sets tenantId for current thread needed for tenant feature. */
@Component
@ConditionalOnExpression("${multitenancy.enabled:true}")
@RequiredArgsConstructor
@Slf4j
public class HttpTenantFilter extends OncePerRequestFilter {

  private static final String[] TENANCY_FILTER_WHITELIST =
      new String[] {
        "/actuator/health",
        "/actuator/health/**",
        "/swagger-ui.html",
        "/favicon.ico",
        "/settings",
        "/settingsadmin"
      };
  private final TenantResolver tenantResolver;

  private final DefaultRequiresTenantFilterMatcher requiresTenantFilterMatcher =
      new DefaultRequiresTenantFilterMatcher();

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {

    TenantContext.clear();
    try {
      if (requiresTenantFilterMatcher.matches(request)) {
        log.debug(
            "Trying to resolve tenant for request coming from URI {}", request.getRequestURI());
        try {
          TenantContext.setCurrentTenant(tenantResolver.resolve());
        } catch (AccessDeniedException denied) {
          // Resolution runs before Spring Security's exception translation filter.
          response.setStatus(HttpServletResponse.SC_FORBIDDEN);
          return;
        }
      } else {
        log.info(
            "Skipping tenant filter for request: {} as it belongs to a tenancy whitelist.",
            request.getRequestURI());
      }
      filterChain.doFilter(request, response);
    } finally {
      TenantContext.clear();
    }
  }

  class DefaultRequiresTenantFilterMatcher implements RequestMatcher {
    @Override
    public boolean matches(HttpServletRequest request) {

      List<String> tenantWhitelist = new ArrayList<>(Arrays.asList(TENANCY_FILTER_WHITELIST));
      return !belongsToWhitelist(request, tenantWhitelist);
    }

    private boolean belongsToWhitelist(HttpServletRequest request, List<String> tenantWhitelist) {
      return tenantWhitelist.parallelStream()
          .anyMatch(request.getRequestURI().toLowerCase()::contains);
    }
  }
}
