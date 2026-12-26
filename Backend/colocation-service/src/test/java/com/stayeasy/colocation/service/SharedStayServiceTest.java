package com.stayeasy.colocation.service;

import com.stayeasy.colocation.client.AccommodationClient;
import com.stayeasy.colocation.dto.AccommodationDto;
import com.stayeasy.colocation.dto.SharedStayRequest;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.StayJoinRequest;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.exception.ForbiddenException;
import com.stayeasy.colocation.mapper.SharedStayMapper;
import com.stayeasy.colocation.repository.SharedStayRepository;
import com.stayeasy.colocation.repository.StayJoinRequestRepository;
import com.stayeasy.colocation.repository.StayMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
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
    @Mock EventPublisher events;
    @Mock CurrentUserService currentUser;
    private SharedStayService service;

    @BeforeEach
    void setUp() {
        service = new SharedStayService(stays, members, joinRequests, new SharedStayMapper(), accommodationClient, events, currentUser);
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
        verify(events, never()).publish(anyString(), anyMap());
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
        verify(events).publish(eq("colocation.joined"), argThat(payload -> "traveler-2".equals(payload.get("userId"))));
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
        verify(events, never()).publish(anyString(), anyMap());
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
