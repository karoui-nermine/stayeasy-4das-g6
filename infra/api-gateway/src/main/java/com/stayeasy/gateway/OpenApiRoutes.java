package com.stayeasy.gateway;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * Documentation de tous les microservices sur une seule page : http://localhost:9000/swagger-ui.html
 * /notification/v3/api-docs lit la documentation de notification-service, trouvé dans Eureka.
 */
@Configuration
public class OpenApiRoutes {

    /** Début de l'adresse -> nom du service dans Eureka. */
    static final Map<String, String> SERVICES = Map.of(
            "notification", "notification-service",
            "accommodation", "accommodation",
            "reservation", "reservation",
            "maintenance", "maintenance",
            "colocation", "colocation",
            "facturation", "facturation",
            "user", "user");

    private final ObjectMapper json;

    public OpenApiRoutes(ObjectMapper json) {
        this.json = json;
    }

    @Bean
    RouteLocator openApiDocs(RouteLocatorBuilder builder) {
        RouteLocatorBuilder.Builder routes = builder.routes();
        SERVICES.forEach((name, service) -> routes.route("docs-" + name, r -> r
                .path("/" + name + "/v3/api-docs").and().method(HttpMethod.GET)
                .filters(f -> f.setPath("/v3/api-docs")
                        .modifyResponseBody(String.class, String.class, (exchange, body) -> Mono.justOrEmpty(throughGateway(body))))
                .uri("lb://" + service)));
        return routes.build();
    }

    /**
     * Complète la documentation avec ce que la Gateway ajoute : les essais passent par elle,
     * avec un jeton Keycloak, et elle répond 401 ou 403 avant d'appeler le service.
     */
    String throughGateway(String body) {
        if (body == null) return null;
        try {
            if (!(json.readTree(body) instanceof ObjectNode doc) || !doc.has("paths")) return body;
            doc.putArray("servers").addObject().put("url", "/").put("description", "API Gateway");
            ObjectNode bearer = child(child(doc, "components"), "securitySchemes").putObject("bearerAuth");
            bearer.put("type", "http").put("scheme", "bearer").put("bearerFormat", "JWT")
                    .put("description", "Jeton Keycloak : champ accessToken de POST /api/auth/login");
            doc.putArray("security").addObject().putArray("bearerAuth");
            for (JsonNode path : doc.get("paths")) {
                for (JsonNode operation : path) {
                    if (!(operation instanceof ObjectNode o) || !o.has("responses")) continue;
                    if (o.path("security").isArray() && o.path("security").isEmpty()) continue; // connexion : sans jeton
                    ObjectNode responses = child(o, "responses");
                    if (!responses.has("401")) responses.putObject("401").put("description", "Jeton absent, invalide ou expiré");
                    if (!responses.has("403")) responses.putObject("403").put("description", "Rôle insuffisant ou ressource d'un autre utilisateur");
                }
            }
            return json.writeValueAsString(doc);
        } catch (JsonProcessingException e) {
            return body;
        }
    }

    private static ObjectNode child(ObjectNode parent, String name) {
        return parent.get(name) instanceof ObjectNode existing ? existing : parent.putObject(name);
    }
}
