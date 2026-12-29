package com.stayeasy.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenApiRoutesTest {

    private final ObjectMapper json = new ObjectMapper();
    private final OpenApiRoutes routes = new OpenApiRoutes(json);

    @Test
    void documentationGetsTheGatewayAddressAndTheToken() throws Exception {
        JsonNode doc = json.readTree(routes.throughGateway("""
                {"openapi":"3.0.1","servers":[{"url":"http://172.18.0.9:8086"}],"paths":{
                  "/api/x":{"get":{"responses":{"200":{"description":"OK"}}}},
                  "/api/auth/login":{"post":{"security":[],"responses":{"200":{"description":"OK"}}}}}}"""));
        assertThat(doc.at("/servers/0/url").asText()).isEqualTo("/");
        assertThat(doc.at("/components/securitySchemes/bearerAuth/scheme").asText()).isEqualTo("bearer");
        assertThat(doc.at("/security/0").has("bearerAuth")).isTrue();
        assertThat(doc.at("/paths/~1api~1x/get/responses").has("401")).isTrue();
        assertThat(doc.at("/paths/~1api~1auth~1login/post/responses").has("401")).isFalse();
    }

    @Test
    void anythingElseIsLeftUnchanged() {
        assertThat(routes.throughGateway("Service indisponible")).isEqualTo("Service indisponible");
        assertThat(routes.throughGateway("{\"status\":503}")).isEqualTo("{\"status\":503}");
    }
}
