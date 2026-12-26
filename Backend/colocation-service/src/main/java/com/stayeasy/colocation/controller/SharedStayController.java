package com.stayeasy.colocation.controller;

import com.stayeasy.colocation.dto.MatchRequest;
import com.stayeasy.colocation.dto.MatchResponse;
import com.stayeasy.colocation.dto.SharedStayRequest;
import com.stayeasy.colocation.dto.SharedStayResponse;
import com.stayeasy.colocation.dto.SharedStayPageResponse;
import com.stayeasy.colocation.dto.StayMemberResponse;
import com.stayeasy.colocation.service.SharedStayService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Sejours partages")
public class SharedStayController {

    private final SharedStayService service;

    public SharedStayController(SharedStayService service) {
        this.service = service;
    }

    @GetMapping("/shared-stays")
    public SharedStayPageResponse all(
            @RequestParam(required = false) String experienceType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return service.findAll(experienceType, dateFrom, dateTo, page, size);
    }

    @GetMapping("/shared-stays/mine")
    public SharedStayPageResponse mine(@RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "12") int size) {
        return service.findMine(page, size);
    }

    @GetMapping("/shared-stays/participating")
    public SharedStayPageResponse participating(@RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "12") int size) {
        return service.findParticipating(page, size);
    }

    @GetMapping("/join-requests/mine")
    public List<com.stayeasy.colocation.dto.JoinRequestResponse> myJoinRequests() {
        return service.findMyJoinRequests();
    }

    @GetMapping("/shared-stays/{id}")
    public SharedStayResponse one(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping("/shared-stays/{id}/members")
    public List<StayMemberResponse> members(@PathVariable Long id) {
        return service.findMembers(id);
    }

    @PostMapping("/shared-stays")
    @ResponseStatus(HttpStatus.CREATED)
    public SharedStayResponse create(@Valid @RequestBody SharedStayRequest request) {
        return service.create(request);
    }

    @PutMapping("/shared-stays/{id}")
    public SharedStayResponse update(@PathVariable Long id, @Valid @RequestBody SharedStayRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/shared-stays/{id}/status")
    public SharedStayResponse status(@PathVariable Long id, @Valid @RequestBody com.stayeasy.colocation.dto.StayStatusRequest request) {
        return service.updateStatus(id, request.getStatus());
    }

    @PostMapping("/shared-stays/{id}/join-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public com.stayeasy.colocation.dto.JoinRequestResponse requestToJoin(@PathVariable Long id) {
        return service.requestToJoin(id);
    }

    @GetMapping("/shared-stays/{id}/join-requests")
    public List<com.stayeasy.colocation.dto.JoinRequestResponse> joinRequests(
            @PathVariable Long id, @RequestParam(required = false, defaultValue = "PENDING") String status) {
        return service.findJoinRequests(id, status);
    }

    @PatchMapping("/join-requests/{requestId}")
    public com.stayeasy.colocation.dto.JoinRequestResponse decideJoinRequest(
            @PathVariable Long requestId, @Valid @RequestBody com.stayeasy.colocation.dto.JoinDecisionRequest request) {
        return service.decideJoinRequest(requestId, request.getDecision());
    }

    @DeleteMapping("/join-requests/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelJoinRequest(@PathVariable Long requestId) {
        service.cancelJoinRequest(requestId);
    }

    @DeleteMapping("/shared-stays/{id}/membership")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable Long id) {
        service.leave(id);
    }

    @PostMapping("/matching/calculate")
    public MatchResponse match(@Valid @RequestBody MatchRequest request) {
        return service.match(request);
    }
}
