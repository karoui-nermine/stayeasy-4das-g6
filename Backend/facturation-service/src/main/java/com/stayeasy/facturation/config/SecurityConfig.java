package com.stayeasy.facturation.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

/** Chaque appel aux factures exige un jeton valide du service User. Le voyageur consulte et paie, le propriétaire gère. */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] MANAGERS = {"PROPRIETAIRE", "ADMIN"};
    private static final String[] READERS = {"PROPRIETAIRE", "ADMIN", "VOYAGEUR_ETUDIANT"};

    /** Accès ouverts au voyageur ; InvoiceService les limite ensuite à ses propres factures. */
    private static final AntPathRequestMatcher[] READ = {
            get("/api/invoices"), get("/api/invoices/{id:[0-9]+}"), get("/api/invoices/{id:[0-9]+}/pdf"),
            get("/api/invoices/{id:[0-9]+}/lines"), get("/api/invoices/reservation/*"),
            get("/api/invoices/stats/dashboard"), get("/api/invoices/mollie/verify/*"),
            antMatcher(HttpMethod.POST, "/api/invoices/{id:[0-9]+}/pay-online"),
            antMatcher(HttpMethod.POST, "/api/invoices/{id:[0-9]+}/promo-code"),
            antMatcher(HttpMethod.DELETE, "/api/invoices/{id:[0-9]+}/promo-code")};

    private static AntPathRequestMatcher get(String path) {
        return antMatcher(HttpMethod.GET, path);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable) // pas de cookie : le jeton est dans l'en-tête Authorization
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(antMatcher("/actuator/health/**"), antMatcher("/actuator/info"), antMatcher("/error"),
                                antMatcher("/swagger-ui.html"), antMatcher("/swagger-ui/**"), antMatcher("/v3/api-docs/**")).permitAll()
                        // Mollie n'a pas de jeton : le service relit lui-même le paiement chez Mollie.
                        .requestMatchers(antMatcher(HttpMethod.POST, "/api/invoices/mollie/webhook")).permitAll()
                        .requestMatchers(READ).hasAnyRole(READERS)
                        .anyRequest().hasAnyRole(MANAGERS))
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter())))
                .build();
    }

    /** Jeton délivré par le service User : HS256, même secret, émetteur et audience que la Gateway. */
    @Bean
    public JwtDecoder jwtDecoder(@Value("${facturation.security.jwt-secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("facturation.security.jwt-secret doit contenir au moins 32 octets");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(bytes, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> audience = jwt -> jwt.getAudience() != null && jwt.getAudience().contains("stayeasy-api")
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Audience absente", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer("stayeasy-user-service"), audience));
        return decoder;
    }

    /** Rôles du jeton (realm_access.roles) convertis en rôles Spring. */
    private static JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Map<String, Object> access = jwt.getClaimAsMap("realm_access");
            Object roles = access == null ? null : access.get("roles");
            Collection<?> names = roles instanceof Collection<?> c ? c : List.of();
            return names.stream().map(r -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r)).toList();
        });
        return converter;
    }
}
