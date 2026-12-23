package com.stayeasy.gateway;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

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
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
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
    ReactiveJwtDecoder jwtDecoder(@Value("${gateway.security.jwt-secret}") String secret) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("gateway.security.jwt-secret must be at least 32 bytes");
        }
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience().contains("stayeasy-api")
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Required audience is missing", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer("stayeasy-user-service"),
                audienceValidator));
        return decoder;
    }

    @Bean
    SecurityWebFilterChain chain(ServerHttpSecurity http, ReactiveJwtDecoder jwtDecoder) {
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
                        .pathMatchers("/actuator/health", "/actuator/info").permitAll()
                        .pathMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register").permitAll()
                        .pathMatchers(HttpMethod.PATCH, "/api/reservations/*/confirm")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers(HttpMethod.GET, "/api/reservations", "/api/reservations/*")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE")
                        .pathMatchers("/api/reservations/**")
                        .hasAnyRole("ADMIN", "VOYAGEUR_ETUDIANT", "PROPRIETAIRE")
                        .pathMatchers("/api/maintenances/**", "/api/interventions/**")
                        .hasAnyRole("ADMIN", "PROPRIETAIRE", "EQUIPE_TECHNIQUE")
                        .pathMatchers("/api/invoices/**", "/api/paiements", "/api/paiements/**",
                                "/api/v1/**")
                        .hasAnyRole("ADMIN", "VOYAGEUR_ETUDIANT", "PROPRIETAIRE")
                        .pathMatchers("/api/notifications/recipient/**", "/api/notifications/send").hasRole("ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PUT, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PATCH, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.DELETE, "/api/accommodations/**", "/api/hebergements/**",
                                "/api/rooms/**", "/api/chambres/**").hasRole("PROPRIETAIRE")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/statut", "/api/users/*")
                        .hasRole("ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/users/*/profil-voyageur",
                                "/api/users/*/profil-proprietaire").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/*/retry").authenticated()
                        .pathMatchers(HttpMethod.POST, "/api/notifications/**").hasRole("ADMIN")
                        .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").authenticated()
                        .anyExchange().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtDecoder(jwtDecoder)
                                .jwtAuthenticationConverter(jwtAuthenticationConverter())))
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
