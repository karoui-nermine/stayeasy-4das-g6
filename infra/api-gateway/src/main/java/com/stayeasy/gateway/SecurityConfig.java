package com.stayeasy.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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

import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Value("${gateway.security.enabled:true}")
    private boolean securityEnabled;

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http) {
        if (!securityEnabled) {
            return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .authorizeExchange(exchange -> exchange.anyExchange().permitAll())
                    .build();
        }

        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        .pathMatchers("/actuator/health", "/actuator/info").permitAll()
                        .pathMatchers("/api/notifications/recipient/**", "/api/notifications/send").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PUT, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PATCH, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.DELETE, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.POST, "/api/maintenances/**", "/api/interventions/**")
                        .hasAnyRole("VOYAGEUR_ETUDIANT", "PROPRIETAIRE", "EQUIPE_TECHNIQUE")
                        .pathMatchers(HttpMethod.PATCH, "/api/maintenances/**", "/api/interventions/**")
                        .hasAnyRole("PROPRIETAIRE", "EQUIPE_TECHNIQUE")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/statut", "/api/users/*")
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/profil-voyageur",
                                "/api/users/*/profil-proprietaire").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/*/retry").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/**").hasRole("ADMIN")
                        .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").authenticated()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .build();
    }

    private Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Object realmAccess = jwt.getClaims().get("realm_access");
            if (!(realmAccess instanceof Map<?, ?> claims)) {
                return List.of();
            }

            Object claimRoles = claims.get("roles");
            if (!(claimRoles instanceof Collection<?> roles)) {
                return List.of();
            }

            return roles.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                    .collect(Collectors.toList());
        });
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }
}
