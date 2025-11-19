package com.example.controller;

import com.example.dto.PaymentRequest;
import com.example.dto.PaymentResponse;
import com.example.service.PaymentService;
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
@RequestMapping("/payments")
public class PaymentController {

    private static final Logger logger = LoggerFactory.getLogger(PaymentController.class);

    @Autowired
    private PaymentService paymentService;

    @PostMapping
    public ResponseEntity<PaymentResponse> processPayment(@RequestBody PaymentRequest request) {
        logger.info("Received payment request for orderId: {}, amount: {}",
                request.getOrderId(), request.getAmount());

        try {
            PaymentResponse response = paymentService.processPayment(request);
            logger.info("Payment processed successfully with id: {}, status: {}",
                    response.getPaymentId(), response.getStatus());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Failed to process payment: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new PaymentResponse(null, request.getOrderId(), request.getAmount(), "FAILED"));
        }
    }

    /**
     * Endpoint that always fails - used for testing circuit breaker
     */
    @PostMapping("/fail")
    public ResponseEntity<PaymentResponse> failPayment(@RequestBody PaymentRequest request) {
        logger.warn("Fail endpoint called - returning 500 error for circuit breaker testing");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new PaymentResponse(null, request.getOrderId(), request.getAmount(), "FAILED"));
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Payment Service is healthy");
    }

    /**
     * Enable failure simulation for circuit breaker testing
     */
    @GetMapping("/simulate-failure/enable")
    public ResponseEntity<String> enableFailureSimulation() {
        logger.warn("Enabling payment failure simulation");
        paymentService.enableFailureSimulation();
        return ResponseEntity.ok("Failure simulation enabled");
    }

    /**
     * Disable failure simulation
     */
    @GetMapping("/simulate-failure/disable")
    public ResponseEntity<String> disableFailureSimulation() {
        logger.info("Disabling payment failure simulation");
        paymentService.disableFailureSimulation();
        return ResponseEntity.ok("Failure simulation disabled");
    }
}