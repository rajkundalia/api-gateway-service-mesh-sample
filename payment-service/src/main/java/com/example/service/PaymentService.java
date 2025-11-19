package com.example.service;

import com.example.dto.NotificationRequest;
import com.example.dto.NotificationResponse;
import com.example.dto.PaymentRequest;
import com.example.dto.PaymentResponse;
import com.example.entity.Payment;
import com.example.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.UUID;

@Service
public class PaymentService {

    private static final Logger logger = LoggerFactory.getLogger(PaymentService.class);

    private volatile boolean simulateFailure = false;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private DiscoveryClient discoveryClient;

    public PaymentResponse processPayment(PaymentRequest request) {

        if (simulateFailure) {
            logger.error("Simulating payment failure for circuit breaker testing");
            throw new RuntimeException("Simulated payment failure");
        }

        String paymentId = UUID.randomUUID().toString();

        // Save payment record
        Payment payment = new Payment(paymentId, request.getOrderId(), request.getAmount(), "SUCCESS");
        paymentRepository.save(payment);
        logger.info("Payment saved: {}", paymentId);

        // Call Notification Service
        try {
            callNotificationService("Order " + request.getOrderId() + " payment processed successfully");
        } catch (Exception e) {
            logger.error("Failed to send notification: {}", e.getMessage());
            // Continue even if notification fails
        }

        return new PaymentResponse(paymentId, request.getOrderId(), request.getAmount(), "SUCCESS");
    }

    /**
     * Call Notification Service using Consul service discovery
     * This call is ALLOWED by authorization policy
     */
    private void callNotificationService(String message) {
        List<ServiceInstance> instances = discoveryClient.getInstances("notification-service");

        if (instances.isEmpty()) {
            logger.warn("No notification-service instances available");
            return;
        }

        ServiceInstance instance = instances.get(0);
        String notificationUrl = instance.getUri().toString() + "/notifications";

        logger.info("Calling notification-service via service discovery at: {}", notificationUrl);

        NotificationRequest notificationRequest = new NotificationRequest(message);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // Add calling service identifier for authorization check
        headers.set("X-Calling-Service", "payment-service");

        HttpEntity<NotificationRequest> entity = new HttpEntity<>(notificationRequest, headers);

        restTemplate.postForObject(notificationUrl, entity, NotificationResponse.class);
        logger.info("Notification sent successfully");
    }

    public void enableFailureSimulation() {
        this.simulateFailure = true;
        logger.warn("Payment failure simulation ENABLED");
    }

    public void disableFailureSimulation() {
        this.simulateFailure = false;
        logger.info("Payment failure simulation DISABLED");
    }
}