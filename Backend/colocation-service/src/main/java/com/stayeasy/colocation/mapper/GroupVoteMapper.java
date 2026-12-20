package com.stayeasy.colocation.mapper;

import com.stayeasy.colocation.dto.GroupVoteRequest;
import com.stayeasy.colocation.dto.GroupVoteResponse;
import com.stayeasy.colocation.entity.GroupVote;
import org.springframework.stereotype.Component;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class GroupVoteMapper {

    public GroupVote toEntity(GroupVoteRequest r) {
        GroupVote e = new GroupVote();
        updateEntity(e, r);
        return e;
    }

    /** Copie uniquement les champs renseignes (les valeurs par defaut de l'entite sont conservees). */
    public void updateEntity(GroupVote e, GroupVoteRequest r) {
        if (r.getSharedStayId() != null) e.setSharedStayId(r.getSharedStayId());
        if (r.getTitle() != null) e.setTitle(r.getTitle());
        if (r.getDeadline() != null) e.setDeadline(r.getDeadline());
        if (r.getOptions() != null) e.setOptions(encode(r.getOptions()));
    }

    public GroupVoteResponse toResponse(GroupVote e) {
        GroupVoteResponse r = new GroupVoteResponse();
        r.setId(e.getId());
        r.setSharedStayId(e.getSharedStayId());
        r.setTitle(e.getTitle());
        r.setDeadline(e.getDeadline());
        r.setStatus(e.getStatus());
        r.setOptions(decode(e.getOptions()));
        return r;
    }

    private String encode(List<String> options) {
        return options.stream().map(String::trim).collect(Collectors.joining("\n"));
    }

    private List<String> decode(String options) {
        if (options == null || options.isBlank()) return List.of();
        return Arrays.asList(options.contains("\n") ? options.split("\\R") : options.split(","));
    }
}
