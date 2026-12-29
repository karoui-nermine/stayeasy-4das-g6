package com.stayeasy.accommodation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

/** Modifier un logement ou une chambre exige un jeton Keycloak valide ; les services vérifient ensuite à qui est le logement. */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable) // pas de cookie : le jeton est dans l'en-tête Authorization
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(antMatcher("/actuator/**"), antMatcher("/error"),
                                antMatcher("/swagger-ui.html"), antMatcher("/swagger-ui/**"), antMatcher("/v3/api-docs/**"),
                                // Lecture : aussi utilisée sans jeton par les autres microservices.
                                antMatcher(HttpMethod.GET, "/api/**"),
                                // Aussi appelé par maintenance-service : RoomService contrôle le jeton interne ou le propriétaire.
                                antMatcher(HttpMethod.PUT, "/api/rooms/*/status")).permitAll()
                        .anyRequest().hasAnyRole("ADMIN", "PROPRIETAIRE"))
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter())))
                .build();
    }

    /** Rôles du jeton Keycloak (resource_access -> apiGateway -> roles) convertis en rôles Spring. */
    private static JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Map<String, Object> access = jwt.getClaimAsMap("resource_access");
            Object client = access == null ? null : access.get("apiGateway");
            Object roles = client instanceof Map<?, ?> c ? c.get("roles") : null;
            Collection<?> names = roles instanceof Collection<?> r ? r : List.of();
            return names.stream().map(name -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + name)).toList();
        });
        return converter;
    }
}
