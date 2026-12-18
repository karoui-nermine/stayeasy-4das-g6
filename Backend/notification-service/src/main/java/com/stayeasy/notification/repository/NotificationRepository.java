package com.stayeasy.notification.repository;

import com.stayeasy.notification.entity.Notification;
import com.stayeasy.notification.entity.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByRecipientIdOrderByCreatedAtDesc(String recipientId);

    List<Notification> findByRecipientIdInOrderByCreatedAtDesc(Collection<String> recipientIds);

    List<Notification> findAllByOrderByCreatedAtDesc();

    List<Notification> findByStatusOrderByCreatedAtDesc(NotificationStatus status);

    boolean existsByEventIdAndRecipientIdAndChannel(String eventId, String recipientId, String channel);
}
