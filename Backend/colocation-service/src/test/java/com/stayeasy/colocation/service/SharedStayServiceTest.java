package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.AccommodationClient;
import com.stayeasy.colocation.dto.AccommodationDto;
import com.stayeasy.colocation.dto.ReservationDto;
import com.stayeasy.colocation.dto.SharedStayRequest;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayJoinRequest;
import com.stayeasy.colocation.entity.StayReservation;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.mapper.SharedStayMapper;
import com.stayeasy.colocation.repository.ActivityRepository;
import com.stayeasy.colocation.repository.SharedStayRepository;
import com.stayeasy.colocation.repository.StayReservationRepository;
import com.stayeasy.colocation.repository.StayJoinRequestRepository;
import com.stayeasy.colocation.repository.StayMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SharedStayServiceTest {
    @Mock SharedStayRepository stays;
    @Mock StayMemberRepository members;
    @Mock StayJoinRequestRepository joinRequests;
    @Mock AccommodationClient accommodationClient;
    @Mock StayNotifier notifier;
    @Mock UserNames names;
    @Mock ActivityRepository activities;
    @Mock StayReservationRepository reservations;
    @Mock ReservationGateway reservationGateway;
    @Mock GroupBilling billing;
    @Mock CurrentUserService currentUser;
    private SharedStayService service;

    @BeforeEach
    void setUp() {
        service = new SharedStayService(stays, members, joinRequests, new SharedStayMapper(), accommodationClient, notifier, currentUser, names,
                activities, reservations, reservationGateway, billing);
    }

    @Test
    void createStoresOrganizerFromVerifiedIdentityAndAddsOrganizerMembership() {
        when(currentUser.id()).thenReturn("creator-1");
        when(currentUser.hasRole("PROPRIETAIRE")).thenReturn(false);
        AccommodationDto accommodation = new AccommodationDto(); accommodation.setId(12L); accommodation.setStatus("ACTIVE"); accommodation.setMaxCapacity(6);
        when(accommodationClient.get(12L)).thenReturn(accommodation);
        when(stays.save(any(SharedStay.class))).thenAnswer(invocation -> {
            SharedStay stay = invocation.getArgument(0);
            stay.setId(7L);
            return stay;
        });

        var response = service.create(validRequest());

        assertEquals(7L, response.getId());
        assertEquals("creator-1", response.getCreatorId());
        assertEquals("OPEN", response.getStatus());
        assertEquals(1, response.getCurrentParticipants());
        verify(members).save(argThat(member -> "creator-1".equals(member.getUserId()) && "ORGANIZER".equals(member.getRole())));
    }

    @Test
    void ownerCannotCreateStayForSomeoneElsesAccommodation() {
        when(currentUser.id()).thenReturn("creator-1");
        when(currentUser.hasRole("PROPRIETAIRE")).thenReturn(true);
        AccommodationDto accommodation = new AccommodationDto();
        accommodation.setId(12L); accommodation.setStatus("ACTIVE");
        accommodation.setOwnerId("someone-else");
        when(accommodationClient.get(12L)).thenReturn(accommodation);

        assertThrows(ForbiddenException.class, () -> service.create(validRequest()));
        verify(stays, never()).save(any());
        verify(members, never()).save(any());
    }

    @Test
    void createRejectsPastOrInvalidDatesBeforeCallingAccommodation() {
        SharedStayRequest request = validRequest();
        request.setStartDate(LocalDate.now().minusDays(1));
        assertThrows(BadRequestException.class, () -> service.create(request));
        verifyNoInteractions(accommodationClient);
    }

    @Test
    void createRejectsEndDateBeforeStart() {
        SharedStayRequest request = validRequest();
        request.setEndDate(request.getStartDate().minusDays(1));
        assertThrows(BadRequestException.class, () -> service.create(request));
    }

    @Test
    void requestToJoinCreatesPendingRequestWithoutAddingMember() {
        when(currentUser.id()).thenReturn("traveler-2");
        SharedStay stay = openStay();
        when(stays.findByIdForUpdate(5L)).thenReturn(Optional.of(stay));
        when(joinRequests.findBySharedStayIdAndUserId(5L, "traveler-2")).thenReturn(Optional.empty());
        when(members.existsBySharedStayIdAndUserIdAndMembershipStatus(5L, "traveler-2", "ACCEPTED")).thenReturn(false);
        when(joinRequests.save(any(StayJoinRequest.class))).thenAnswer(invocation -> {
            StayJoinRequest request = invocation.getArgument(0);
            request.setId(44L);
            return request;
        });

        var response = service.requestToJoin(5L);

        assertEquals("PENDING", response.getStatus());
        assertEquals("traveler-2", response.getUserId());
        verify(members, never()).save(any());
        verify(notifier).organizer(eq("requested"), eq(stay), argThat(d -> "traveler-2".equals(d.get("userId"))));
    }

    @Test
    void approvalAddsMemberAndPublishesJoinedEvent() {
        when(currentUser.id()).thenReturn("organizer-1");
        SharedStay stay = openStay();
        stay.setCreatorId("organizer-1");
        stay.setCurrentParticipants(1);
        stay.setMaxParticipants(2);
        StayJoinRequest request = new StayJoinRequest();
        request.setId(44L); request.setSharedStayId(5L); request.setUserId("traveler-2"); request.setStatus("PENDING");
        when(joinRequests.findById(44L)).thenReturn(Optional.of(request));
        when(joinRequests.findByIdForUpdate(44L)).thenReturn(Optional.of(request));
        when(stays.findByIdForUpdate(5L)).thenReturn(Optional.of(stay));
        when(stays.save(any(SharedStay.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(joinRequests.save(any(StayJoinRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.decideJoinRequest(44L, "APPROVE");

        assertEquals("APPROVED", response.getStatus());
        assertEquals(2, stay.getCurrentParticipants());
        assertEquals("FULL", stay.getStatus());
        verify(members).save(argThat(member -> "traveler-2".equals(member.getUserId()) && "ACCEPTED".equals(member.getMembershipStatus())));
        verify(notifier).group(eq("joined"), eq(stay), argThat(d -> "traveler-2".equals(d.get("userId"))));
        verify(billing).requestAll(stay);
    }

    @Test
    void approvalRejectsAtCapacityWithoutPublishing() {
        when(currentUser.id()).thenReturn("organizer-1");
        SharedStay stay = openStay();
        stay.setCreatorId("organizer-1"); stay.setCurrentParticipants(3); stay.setMaxParticipants(3);
        StayJoinRequest request = new StayJoinRequest();
        request.setId(44L); request.setSharedStayId(5L); request.setUserId("traveler-2"); request.setStatus("PENDING");
        when(joinRequests.findById(44L)).thenReturn(Optional.of(request));
        when(joinRequests.findByIdForUpdate(44L)).thenReturn(Optional.of(request));
        when(stays.findByIdForUpdate(5L)).thenReturn(Optional.of(stay));

        assertThrows(ConflictException.class, () -> service.decideJoinRequest(44L, "APPROVE"));
        verify(members, never()).save(any());
        verifyNoInteractions(notifier);
    }

    /** Le séjour clôturé n'accepte plus de monde, mais son groupe vote et s'inscrit toujours aux activités. */
    @Test
    void aClosedStayStillLetsTheGroupPlan() {
        SharedStay stay = openStay();
        stay.setStatus("CLOSED");
        assertDoesNotThrow(() -> service.requirePlanningOpen(stay));
        stay.setStatus("CANCELLED");
        assertThrows(ConflictException.class, () -> service.requirePlanningOpen(stay));
    }

    @Test
    void cancellingAStayCancelsItsReservationAndTellsEveryone() {
        when(currentUser.id()).thenReturn("organizer-1");
        SharedStay stay = openStay();
        StayReservation booked = new StayReservation();
        booked.setReservationId(90L); booked.setStatus("CONFIRMED");
        StayJoinRequest waiting = new StayJoinRequest(); waiting.setUserId("traveler-3");
        ReservationDto cancelled = new ReservationDto(); cancelled.setStatus("CANCELLED");
        when(stays.findByIdForUpdate(5L)).thenReturn(Optional.of(stay));
        when(stays.save(stay)).thenReturn(stay);
        when(notifier.participants(stay)).thenReturn(List.of("traveler-2"));
        when(joinRequests.findBySharedStayIdAndStatusOrderByRequestedAtAsc(5L, "PENDING")).thenReturn(List.of(waiting));
        when(reservations.findBySharedStayIdOrderByIdDesc(5L)).thenReturn(List.of(booked));
        when(reservationGateway.cancel(90L)).thenReturn(cancelled);

        assertEquals("CANCELLED", service.updateStatus(5L, "CANCELLED").getStatus());

        assertEquals("CANCELLED", booked.getStatus());
        verify(notifier).send(eq("cancelled"), eq(stay), eq(true), eq(List.of("traveler-2", "traveler-3")), anyMap());
    }

    private SharedStayRequest validRequest() {
        SharedStayRequest request = new SharedStayRequest();
        request.setTitle("Weekend nature");
        request.setStartDate(LocalDate.now().plusDays(2));
        request.setEndDate(LocalDate.now().plusDays(4));
        request.setMaxParticipants(4);
        request.setExperienceType("NATURE");
        request.setAccommodationId(12L);
        return request;
    }

    private SharedStay openStay() {
        SharedStay stay = new SharedStay();
        stay.setId(5L); stay.setTitle("Weekend nature"); stay.setCreatorId("organizer-1");
        stay.setStatus("OPEN"); stay.setStartDate(LocalDate.now().plusDays(2)); stay.setEndDate(LocalDate.now().plusDays(4));
        stay.setMaxParticipants(4); stay.setCurrentParticipants(1);
        return stay;
    }
}
