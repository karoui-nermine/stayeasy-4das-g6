package com.stayeasy.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Map;


import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Value("${gateway.security.enabled:true}")
    private boolean securityEnabled;

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(
                "http://localhost:3000",
                "http://localhost:4200",
                "http://localhost:4300",
                "http://127.0.0.1:4300"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http) {
        if (!securityEnabled) {
            return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                    .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                    .build();
        }

        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeExchange(exchange -> exchange
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll()
                        // La documentation se lit sans jeton ; les essais, eux, demandent un jeton.
                        .pathMatchers(HttpMethod.GET, "/*/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html",
                                "/swagger-ui/**", "/webjars/**").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register",
                                "/api/auth/keycloak").permitAll()
                        .pathMatchers(HttpMethod.PATCH, "/api/reservations/*/confirm")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PATCH, "/api/reservations/*/reject").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.GET, "/api/reservations", "/api/reservations/*")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers("/api/reservations/**")
                        .hasAnyRole("ADMIN", "VOYAGEUR_ETUDIANT", "PROPRIETAIRE")
                        // Le technicien ne se choisit pas lui-même : c'est le propriétaire ou l'administrateur.
                        .pathMatchers(HttpMethod.PATCH, "/api/maintenances/*/assign")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers("/api/maintenances/**", "/api/interventions/**")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE", "EQUIPE_TECHNIQUE")
                        .pathMatchers("/api/invoices/**", "/api/paiements", "/api/paiements/**",
                                "/api/v1/**")
                        .hasAnyRole("ADMIN", "VOYAGEUR_ETUDIANT", "PROPRIETAIRE")
                        .pathMatchers("/api/notifications/recipient/**", "/api/notifications/send").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PUT, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PATCH, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers(HttpMethod.DELETE, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/statut", "/api/users/*")
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/profil-voyageur",
                                "/api/users/*/profil-proprietaire").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/*/retry").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/**").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/notifications/*").hasRole("ADMIN")
                        .anyExchange().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    /** Transforme chaque rôle Keycloak du jeton en autorité Spring : PROPRIETAIRE devient ROLE_PROPRIETAIRE. */
    private Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            // resource_access -> apiGateway -> roles : les rôles de l'utilisateur pour le client apiGateway
            Map<String, Object> access = jwt.getClaimAsMap("resource_access");
            Object client = access == null ? null : access.get("apiGateway");
            Object roles = client instanceof Map<?, ?> c ? c.get("roles") : null;
            Collection<?> names = roles instanceof Collection<?> r ? r : List.of();
            return names.stream().map(name -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + name)).toList();
        });
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
