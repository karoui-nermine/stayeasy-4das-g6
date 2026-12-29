package com.stayeasy.colocation.service;

import com.stayeasy.colocation.dto.GroupVoteRequest;
import com.stayeasy.colocation.entity.GroupVote;
import com.stayeasy.colocation.entity.SharedStay;
import com.stayeasy.colocation.entity.VoteBallot;
import com.stayeasy.colocation.exception.BadRequestException;
import com.stayeasy.colocation.mapper.GroupVoteMapper;
import com.stayeasy.colocation.repository.GroupVoteRepository;
import com.stayeasy.colocation.repository.VoteBallotRepository;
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
class GroupVoteServiceTest {
    @Mock GroupVoteRepository votes;
    @Mock VoteBallotRepository ballots;
    @Mock SharedStayService stays;
    @Mock CurrentUserService currentUser;
    @Mock StayNotifier notifier;
    @Mock UserNames names;
    private GroupVoteService service;

    @BeforeEach void setUp() { service = new GroupVoteService(votes, ballots, new GroupVoteMapper(), stays, currentUser, notifier, names); }

    @Test void createKeepsOptionsAsSeparateChoicesAndForcesOpenStatus() {
        GroupVoteRequest request = request();
        SharedStay stay = stay();
        when(stays.requireStay(3L)).thenReturn(stay);
        when(votes.save(any(GroupVote.class))).thenAnswer(call -> { GroupVote vote = call.getArgument(0); vote.setId(8L); return vote; });

        var response = service.create(request);

        assertEquals(2, response.getOptions().size());
        assertEquals("OPEN", response.getStatus());
        verify(stays).requireOrganizer(stay);
    }

    @Test void castStoresAuthenticatedVoterAndAllowsOnlyListedOption() {
        GroupVote vote = new GroupVote();
        vote.setId(8L); vote.setTitle("Dinner"); vote.setSharedStayId(3L); vote.setStatus("OPEN");
        vote.setDeadline(LocalDateTime.now().plusHours(1)); vote.setOptions("Picnic\nRandonnée");
        when(votes.findById(8L)).thenReturn(Optional.of(vote));
        when(stays.requireStay(3L)).thenReturn(stay());
        when(currentUser.id()).thenReturn("traveler-2");
        when(stays.requireMembershipStatus(3L, "traveler-2")).thenReturn("ACCEPTED");
        when(ballots.findByVoteIdAndUserId(8L, "traveler-2")).thenReturn(Optional.empty());
        when(ballots.save(any(VoteBallot.class))).thenAnswer(call -> call.getArgument(0));

        var response = service.cast(8L, "Picnic");

        assertEquals("Picnic", response.getOption());
        verify(ballots).save(argThat(ballot -> "traveler-2".equals(ballot.getUserId()) && "Picnic".equals(ballot.getOptionLabel())));
        assertThrows(BadRequestException.class, () -> service.cast(8L, "Invalid"));
    }

    private GroupVoteRequest request() {
        GroupVoteRequest request = new GroupVoteRequest(); request.setSharedStayId(3L); request.setTitle("Dinner");
        request.setDeadline(LocalDateTime.now().plusDays(1)); request.setOptions(java.util.List.of("Couscous", "Picnic")); return request;
    }
    private SharedStay stay() {
        SharedStay stay = new SharedStay(); stay.setId(3L); stay.setStatus("OPEN");
        stay.setStartDate(LocalDate.now().plusDays(1)); stay.setEndDate(LocalDate.now().plusDays(3)); return stay;
    }
}
