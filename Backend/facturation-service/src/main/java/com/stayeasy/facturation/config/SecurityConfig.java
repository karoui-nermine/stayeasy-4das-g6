package com.stayeasy.facturation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

/** Chaque appel aux factures exige un jeton Keycloak valide (clés du realm, voir application.properties). Le voyageur consulte et paie, le propriétaire gère. */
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
            antMatcher(HttpMethod.POST, "/api/invoices/mollie/demo/*/*"),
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
                        .requestMatchers(antMatcher("/actuator/health/**"), antMatcher("/actuator/info"), antMatcher("/actuator/prometheus"), antMatcher("/error"),
                                antMatcher("/swagger-ui.html"), antMatcher("/swagger-ui/**"), antMatcher("/v3/api-docs/**")).permitAll()
                        // Mollie n'a pas de jeton : le service relit lui-même le paiement chez Mollie.
                        .requestMatchers(antMatcher(HttpMethod.POST, "/api/invoices/mollie/webhook")).permitAll()
                        .requestMatchers(READ).hasAnyRole(READERS)
                        .anyRequest().hasAnyRole(MANAGERS))
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter())))
                .build();
    }

    /** Rôles du jeton Keycloak convertis en rôles Spring. */
    private static JwtAuthenticationConverter converter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            // resource_access -> apiGateway -> roles : les rôles de l'utilisateur pour le client apiGateway
            Map<String, Object> access = jwt.getClaimAsMap("resource_access");
            Object client = access == null ? null : access.get("apiGateway");
            Object roles = client instanceof Map<?, ?> c ? c.get("roles") : null;
            Collection<?> names = roles instanceof Collection<?> r ? r : List.of();
            return names.stream().map(name -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + name)).toList();
        });
        return converter;
    }
}
