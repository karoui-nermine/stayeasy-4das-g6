package com.stayeasy.accommodation.exception;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;

/** Erreur au format Problem Details (RFC 9457), avec les champs déjà lus par le front : error et message. */
public record ErrorResponse(LocalDateTime timestamp, int status, String error, String message) {
    @JsonProperty public String type() { return "about:blank"; }
    @JsonProperty public String title() { return error; }
    @JsonProperty public String detail() { return message; }
}
