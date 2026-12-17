package de.caritas.cob.consultingtypeservice.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Compare the service-owned Spring MVC registrations in both directions with the provider specs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.profiles.active=testing")
class ApiRouteContractIT {

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping mappings;

  @Test
  void everyServiceRouteMatchesItsOpenApiOperation() throws IOException {
    Set<String> registered = new TreeSet<>();
    for (var entry : mappings.getHandlerMethods().entrySet()) {
      var handler = entry.getValue();
      if (!handler
          .getBeanType()
          .getPackageName()
          .startsWith("de.caritas.cob.consultingtypeservice.")) {
        continue;
      }
      var mapping = entry.getKey();
      var methods = mapping.getMethodsCondition().getMethods();
      assertThat(methods).as("Explicit HTTP method for %s", handler).isNotEmpty();
      for (String pattern : mapping.getPatternValues()) {
        for (RequestMethod method : methods) {
          String route = method.name() + " " + pattern;
          if (handler.getMethod().isDefault()) {
            // Explicitly marked "not yet implemented" in the historical provider spec.
            assertThat(route)
                .as("Generated default handler without an implementation")
                .isEqualTo("GET /topic/{id}");
          }
          registered.add(route);
        }
      }
    }
    var expected = contractOperations();
    // The single bundled PNG handler serves a static asset outside the provider contracts.
    expected.add("GET /topic/public/icons/{fileName:.+}");
    assertThat(registered).containsExactlyInAnyOrderElementsOf(expected);
  }

  private static Set<String> contractOperations() throws IOException {
    Set<String> operations = new TreeSet<>();
    var yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
    try (var files = Files.list(Path.of("api"))) {
      for (var file : files.filter(path -> path.toString().matches(".*\\.ya?ml")).toList()) {
        try (var spec = Files.newInputStream(file)) {
          Map<String, Object> document = yaml.load(spec);
          var paths = (Map<?, ?>) document.get("paths");
          for (var entry : paths.entrySet()) {
            var item = (Map<?, ?>) entry.getValue();
            for (RequestMethod method : RequestMethod.values()) {
              if (item.containsKey(method.name().toLowerCase(java.util.Locale.ROOT))) {
                String route = method + " " + entry.getKey();
                assertThat(operations.add(route))
                    .as("Unique route in %s: %s", file, route)
                    .isTrue();
              }
            }
          }
        }
      }
    }
    assertThat(operations).isNotEmpty();
    return operations;
  }
}
