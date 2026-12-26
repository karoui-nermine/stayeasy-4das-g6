package com.stayeasy.facturation.security;

/** Abstraction d'identité pour séparer la logique métier du mécanisme d'authentification (JWT Keycloak). */
public interface IdentityProvider {

    /** Vrai si la personne connectée ne doit voir que ses propres factures. */
    boolean isSecurityEnabled();

    String getCurrentUserId();

    String getCurrentUserRole();

    /** E-mail vérifié de la personne connectée, sinon null. */
    default String getVerifiedEmail() {
        return null;
    }
}
