package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.FeedbackRequest;
import com.stayeasy.colocation.entity.Feedback;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.exception.ConflictException;
import com.stayeasy.colocation.mapper.FeedbackMapper;
import com.stayeasy.colocation.repository.FeedbackRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FeedbackServiceTest {
    @Mock FeedbackRepository feedbacks;
    @Mock SharedStayService stays;
    @Mock CurrentUserService currentUser;
    private FeedbackService service;

    @BeforeEach void setUp() { service = new FeedbackService(feedbacks, new FeedbackMapper(), stays, currentUser); }

    @Test void createUsesAuthenticatedIdentityAndOnlyAllowsCompletedStayMember() {
        SharedStay stay = new SharedStay(); stay.setId(4L); stay.setEndDate(LocalDate.now().minusDays(1)); stay.setStatus("COMPLETED");
        when(currentUser.id()).thenReturn("traveler-2");
        when(stays.requireStay(4L)).thenReturn(stay);
        when(stays.requireMembershipStatus(4L, "traveler-2")).thenReturn("ACCEPTED");
        when(feedbacks.existsBySharedStayIdAndUserId(4L, "traveler-2")).thenReturn(false);
        when(feedbacks.save(any(Feedback.class))).thenAnswer(call -> { Feedback feedback = call.getArgument(0); feedback.setId(9L); return feedback; });
        FeedbackRequest request = new FeedbackRequest(); request.setSharedStayId(4L); request.setRating(5); request.setComment("Great trip");

        var response = service.create(request);

        assertEquals("traveler-2", response.getUserId());
        assertEquals(5, response.getRating());
    }

    @Test void createRejectsFeedbackBeforeStayEnd() {
        SharedStay stay = new SharedStay(); stay.setId(4L); stay.setEndDate(LocalDate.now()); stay.setStatus("OPEN");
        when(currentUser.id()).thenReturn("traveler-2");
        when(stays.requireStay(4L)).thenReturn(stay);
        when(stays.requireMembershipStatus(4L, "traveler-2")).thenReturn("ACCEPTED");
        FeedbackRequest request = new FeedbackRequest(); request.setSharedStayId(4L); request.setRating(4);

        assertThrows(ConflictException.class, () -> service.create(request));
        verify(feedbacks, never()).save(any());
    }
}
