package com.example.service;

import com.example.dto.NotificationRequest;
import com.example.dto.NotificationResponse;
import com.example.dto.OrderRequest;
import com.example.dto.OrderResponse;
import com.example.dto.PaymentRequest;
import com.example.dto.PaymentResponse;
import com.example.entity.Order;
import com.example.repository.OrderRepository;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {

    private static final Logger logger = LoggerFactory.getLogger(OrderService.class);

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private DiscoveryClient discoveryClient;

    /**
     * Create order with circuit breaker protection
     * Falls back to PAYMENT_PENDING status if payment service fails
     */
    @CircuitBreaker(name = "payment", fallbackMethod = "createOrderFallback")
    @Retry(name = "payment")
    public OrderResponse createOrder(OrderRequest request) {
        String orderId = UUID.randomUUID().toString();

        // Save order with PENDING status
        Order order = new Order(orderId, request.getItem(), request.getAmount(), "PENDING");
        orderRepository.save(order);
        logger.info("Order saved with PENDING status: {}", orderId);

        // Call Payment Service via service discovery
        PaymentResponse paymentResponse = callPaymentService(orderId, request.getAmount());

        if ("SUCCESS".equals(paymentResponse.getStatus())) {
            order.setStatus("COMPLETED");
            orderRepository.save(order);
            logger.info("Order completed successfully: {}", orderId);
        } else {
            order.setStatus("PAYMENT_FAILED");
            orderRepository.save(order);
            logger.warn("Payment failed for order: {}", orderId);
        }

        return new OrderResponse(orderId, order.getItem(), order.getAmount(), order.getStatus());
    }

    /**
     * Fallback method when circuit breaker opens
     * Returns order with PAYMENT_PENDING status
     */
    public OrderResponse createOrderFallback(OrderRequest request, Exception e) {
        logger.warn("Circuit breaker OPEN - using fallback for order creation. Error: {}",
                e.getMessage());

        String orderId = UUID.randomUUID().toString();
        Order order = new Order(orderId, request.getItem(), request.getAmount(), "PAYMENT_PENDING");
        orderRepository.save(order);

        logger.info("Order created with PAYMENT_PENDING status due to circuit breaker: {}", orderId);

        return new OrderResponse(orderId, order.getItem(), order.getAmount(), "PAYMENT_PENDING");
    }

    /**
     * Call Payment Service using Consul service discovery
     * Demonstrates service mesh service discovery pattern
     */
    private PaymentResponse callPaymentService(String orderId, BigDecimal amount) {
        // Use Consul to discover Payment Service instances
        List<ServiceInstance> instances = discoveryClient.getInstances("payment-service");

        if (instances.isEmpty()) {
            logger.error("No payment-service instances available");
            throw new RuntimeException("Payment service not available");
        }

        ServiceInstance instance = instances.get(0);
        String paymentUrl = instance.getUri().toString() + "/payments";

        logger.info("Calling payment-service via service discovery at: {}", paymentUrl);

        PaymentRequest paymentRequest = new PaymentRequest(orderId, amount);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<PaymentRequest> entity = new HttpEntity<>(paymentRequest, headers);

        return restTemplate.postForObject(paymentUrl, entity, PaymentResponse.class);
    }

    /**
     * Test method to demonstrate Consul Intentions
     * Order Service should NOT be allowed to call Notification Service directly -
     * The call fails (403 or connection refused) because Consul's service mesh blocks it at the infrastructure level.
     */
    public void testDirectNotification(NotificationRequest request) {
        List<ServiceInstance> instances = discoveryClient.getInstances("notification-service");

        if (instances.isEmpty()) {
            throw new RuntimeException("Notification service not available");
        }

        ServiceInstance instance = instances.get(0);
        String notificationUrl = instance.getUri().toString() + "/notifications";

        logger.info("Attempting direct call to notification-service at: {}", notificationUrl);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        // Add calling service identifier for authorization check
        headers.set("X-Calling-Service", "order-service");

        HttpEntity<NotificationRequest> entity = new HttpEntity<>(request, headers);

        restTemplate.postForObject(notificationUrl, entity, NotificationResponse.class);
    }
}