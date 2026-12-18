package com.stayeasy.notification.mapper;

import com.stayeasy.notification.dto.NotificationResponse;
import com.stayeasy.notification.entity.Notification;
import org.springframework.stereotype.Component;

@Component
public class NotificationMapper {

    public NotificationResponse toResponse(Notification e) {
        NotificationResponse r = new NotificationResponse();
        r.setId(e.getId());
        r.setEventId(e.getEventId());
        r.setRecipientId(e.getRecipientId());
        r.setUserId(e.getRecipientId());
        r.setRecipientRole(e.getRecipientRole());
        r.setRecipientEmail(e.getRecipientEmail());
        r.setSourceService(e.getSourceService());
        r.setType(e.getType());
        r.setTitle(e.getTitle());
        r.setMessage(e.getMessage());
        r.setChannel(e.getChannel());
        r.setStatus(e.getStatus());
        r.setCreatedAt(e.getCreatedAt());
        r.setSentAt(e.getSentAt());
        r.setReadAt(e.getReadAt());
        r.setRetryCount(e.getRetryCount());
        r.setLastError(e.getLastError());
        return r;
    }
}
