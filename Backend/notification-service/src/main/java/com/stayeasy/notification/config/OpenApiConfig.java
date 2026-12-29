package com.stayeasy.notification.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Documentation OpenAPI : jeton bearer et réponses d'erreur communes, reprises dans le contrôleur par leur nom. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info().title("Notification").version("1.0.0")
                        .description("Microservice Notification (MS6) de StayEasy. Il reçoit les événements des autres "
                                + "services par RabbitMQ et lit l'e-mail du destinataire dans User avec OpenFeign."))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"))
                        .addSchemas("Erreur", new ObjectSchema()
                                .description("Problem Details (RFC 9457)")
                                .addProperty("type", new StringSchema().example("about:blank"))
                                .addProperty("title", new StringSchema().example("Not Found"))
                                .addProperty("status", new IntegerSchema().example(404))
                                .addProperty("detail", new StringSchema().example("Notification introuvable : 42"))
                                .addProperty("instance", new StringSchema().example("/api/notifications/42")))
                        .addResponses("DonneesInvalides", error("Données invalides : le champ refusé est indiqué"))
                        .addResponses("SansJeton", new ApiResponse().description("Jeton absent, invalide ou expiré (réponse de la Gateway)"))
                        .addResponses("Interdit", error("Rôle insuffisant, ou notification d'un autre utilisateur"))
                        .addResponses("Introuvable", error("Notification ou utilisateur introuvable"))
                        .addResponses("Conflit", error("Action impossible dans l'état actuel de la notification"))
                        .addResponses("ServiceArrete", error("Le service User ne répond pas")));
    }

    private static ApiResponse error(String description) {
        return new ApiResponse().description(description).content(new Content().addMediaType("application/problem+json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/Erreur"))));
    }
}
