package com.example.controller;

import com.example.dto.NotificationRequest;
import com.example.dto.NotificationResponse;
import com.example.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private static final Logger logger = LoggerFactory.getLogger(NotificationController.class);

    @Autowired
    private NotificationService notificationService;

    @PostMapping
    public ResponseEntity<NotificationResponse> sendNotification(
            @RequestBody NotificationRequest request,
            @RequestHeader(value = "X-Calling-Service", required = false) String callingService) {

        // Simulate service mesh authorization policy
        // Policy: Only payment-service can call notification-service
        // order-service direct calls are DENIED
        if ("order-service".equals(callingService)) {
            logger.warn("Direct call from order-service DENIED by authorization policy");
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new NotificationResponse(null, "Access Denied by Authorization Policy", false));
        }

        logger.info("Received notification request from: {} - Message: {}",
                callingService != null ? callingService : "unknown",
                request.getMessage());

        NotificationResponse response = notificationService.sendNotification(request);
        logger.info("Notification sent successfully with id: {}", response.getNotificationId());
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Notification Service is healthy");
    }
}