package com.example.service;

import com.example.dto.NotificationRequest;
import com.example.dto.NotificationResponse;
import com.example.entity.Notification;
import com.example.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class NotificationService {

    private static final Logger logger = LoggerFactory.getLogger(NotificationService.class);

    @Autowired
    private NotificationRepository notificationRepository;

    public NotificationResponse sendNotification(NotificationRequest request) {
        String notificationId = UUID.randomUUID().toString();

        // Save notification record
        Notification notification = new Notification(
                notificationId,
                request.getMessage(),
                true,
                LocalDateTime.now()
        );

        notificationRepository.save(notification);
        logger.info("Notification saved and sent: {} - {}", notificationId, request.getMessage());

        return new NotificationResponse(notificationId, request.getMessage(), true);
    }
}