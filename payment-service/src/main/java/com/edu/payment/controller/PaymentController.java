package com.edu.payment.controller;

import com.edu.payment.repository.PaymentTransactionRepository;
import com.edu.payment.service.PaymentSagaListener;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class PaymentController {

    private final PaymentTransactionRepository paymentRepository;
    private final PaymentSagaListener sagaListener;

    public PaymentController(PaymentTransactionRepository paymentRepository, PaymentSagaListener sagaListener) {
        this.paymentRepository = paymentRepository;
        this.sagaListener = sagaListener;
    }

    @GetMapping("/payments")
    public Map<String, Object> listPayments() {
        return Map.of("payments", paymentRepository.findAll());
    }

    @PostMapping("/debug/config")
    public Map<String, Object> configure(
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Long delayMs,
            @RequestParam(required = false) Boolean refundEnabled) {
        sagaListener.configure(mode, delayMs, refundEnabled);
        return stats();
    }

    @PostMapping("/debug/reset-db")
    public Map<String, Object> resetDb() {
        paymentRepository.deleteAll();
        sagaListener.resetAll();
        return stats();
    }

    @GetMapping("/debug/stats")
    public Map<String, Object> stats() {
        Map<String, Object> res = new LinkedHashMap<>(sagaListener.state());
        res.put("totalTransactions", paymentRepository.count());
        res.put("paidCount", paymentRepository.countByStatus("PAID"));
        res.put("declinedCount", paymentRepository.countByStatus("DECLINED"));
        res.put("refundedCount", paymentRepository.countByStatus("REFUNDED"));
        res.put("transactions", paymentRepository.findAll());
        return res;
    }
}
