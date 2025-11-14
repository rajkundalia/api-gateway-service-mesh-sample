package com.example.controller;

import com.example.dto.NotificationRequest;
import com.example.dto.OrderRequest;
import com.example.dto.OrderResponse;
import com.example.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private static final Logger logger = LoggerFactory.getLogger(OrderController.class);

    @Autowired
    private OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(@RequestBody OrderRequest request) {
        logger.info("Received order creation request for item: {}, amount: {}", 
                    request.getItem(), request.getAmount());
        
        try {
            OrderResponse response = orderService.createOrder(request);
            logger.info("Order created successfully with id: {}, status: {}", 
                       response.getOrderId(), response.getStatus());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Failed to create order: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new OrderResponse(null, request.getItem(), request.getAmount(), "FAILED"));
        }
    }

    /**
     * Test endpoint to demonstrate Consul Intentions
     * Order Service trying to directly call Notification Service should be denied
     */
    @PostMapping("/test-notification")
    public ResponseEntity<String> testDirectNotification(@RequestBody NotificationRequest request) {
        logger.info("Testing direct notification call (should be denied by Consul Intentions)");
        
        try {
            orderService.testDirectNotification(request);
            return ResponseEntity.ok("Notification sent successfully");
        } catch (Exception e) {
            logger.error("Direct notification failed (expected due to Consul Intentions): {}", 
                        e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Access denied by service mesh authorization policy");
        }
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Order Service is healthy");
    }
}