package com.stayeasy.facturation.controller;

import com.stayeasy.facturation.dto.PromoCodeActivation;
import com.stayeasy.facturation.dto.PromoCodeRequest;
import com.stayeasy.facturation.dto.PromoCodeResponse;
import com.stayeasy.facturation.service.PromoCodeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Gestion des codes promo, réservée au propriétaire et à l'administrateur (voir SecurityConfig). */
@RestController
@RequestMapping("/api/invoices/promo-codes")
@Tag(name = "Codes promo")
public class PromoCodeController {

    private final PromoCodeService service;

    public PromoCodeController(PromoCodeService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Lister les codes promo avec leurs utilisations")
    public List<PromoCodeResponse> findAll() {
        return service.findAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Créer un code promo")
    public PromoCodeResponse create(@Valid @RequestBody PromoCodeRequest request) {
        return service.create(request);
    }

    @PatchMapping("/{code}")
    @Operation(summary = "Activer ou désactiver un code promo")
    public PromoCodeResponse setActive(@PathVariable String code, @Valid @RequestBody PromoCodeActivation request) {
        return service.setActive(code, request.active());
    }
}
