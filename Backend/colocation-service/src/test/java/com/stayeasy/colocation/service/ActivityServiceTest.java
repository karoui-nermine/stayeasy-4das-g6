package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.ActivityRequest;
import com.stayeasy.colocation.entity.Activity;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.mapper.ActivityMapper;
import com.stayeasy.colocation.repository.ActivityParticipantRepository;
import com.stayeasy.colocation.repository.ActivityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ActivityServiceTest {
    @Mock ActivityRepository activities;
    @Mock ActivityParticipantRepository participants;
    @Mock SharedStayService stays;
    @Mock CurrentUserService currentUser;
    @Mock StayNotifier notifier;
    @Mock UserNames names;
    private ActivityService service;

    @BeforeEach void setUp() { service = new ActivityService(activities, participants, new ActivityMapper(), stays, currentUser, notifier, names); }

    @Test void registerUsesCurrentUserAndReturnsRegistration() {
        Activity activity = new Activity(); activity.setId(7L); activity.setSharedStayId(3L); activity.setTitle("Hike");
        activity.setActivityDate(LocalDateTime.now().plusDays(2));
        when(activities.findById(7L)).thenReturn(Optional.of(activity));
        when(stays.requireStay(3L)).thenReturn(stay());
        when(currentUser.id()).thenReturn("traveler-2");
        when(stays.requireMembershipStatus(3L, "traveler-2")).thenReturn("ACCEPTED");
        when(participants.findByActivityIdAndUserId(7L, "traveler-2")).thenReturn(Optional.empty());
        when(participants.save(any())).thenAnswer(call -> { var p = call.getArgument(0, com.stayeasy.colocation.entity.ActivityParticipant.class); p.setId(10L); return p; });

        var response = service.register(7L);

        assertEquals(7L, response.getActivityId());
        assertEquals("traveler-2", response.getUserId());
    }

    @Test void organizerCannotRegisterToTheirOwnActivity() {
        Activity activity = new Activity(); activity.setId(7L); activity.setSharedStayId(3L); activity.setActivityDate(LocalDateTime.now().plusDays(2));
        SharedStay stay = stay(); stay.setCreatorId("organizer-1");
        when(activities.findById(7L)).thenReturn(Optional.of(activity));
        when(stays.requireStay(3L)).thenReturn(stay);
        when(currentUser.id()).thenReturn("organizer-1");

        assertThrows(com.stayeasy.colocation.exception.ForbiddenException.class, () -> service.register(7L));
        verify(participants, never()).save(any());
    }

    @Test void createRejectsActivityOutsideStayDates() {
        ActivityRequest request = new ActivityRequest(); request.setSharedStayId(3L); request.setTitle("Hike");
        request.setActivityDate(LocalDateTime.now().plusDays(5));
        when(stays.requireStay(3L)).thenReturn(stay());

        assertThrows(BadRequestException.class, () -> service.create(request));
        verify(activities, never()).save(any());
    }

    private SharedStay stay() {
        SharedStay stay = new SharedStay(); stay.setId(3L); stay.setStatus("OPEN");
        stay.setStartDate(LocalDate.now().plusDays(1)); stay.setEndDate(LocalDate.now().plusDays(3)); return stay;
    }
}
