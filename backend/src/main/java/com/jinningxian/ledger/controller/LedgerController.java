package com.jinningxian.ledger.controller;

import com.jinningxian.ledger.dto.LedgerVerificationResponse;
import com.jinningxian.ledger.dto.MonthlyBalanceSnapshotResponse;
import com.jinningxian.ledger.dto.MonthlyReconciliationResponse;
import com.jinningxian.ledger.service.LedgerVerificationService;
import com.jinningxian.ledger.service.MonthlyBalanceSnapshotService;
import com.jinningxian.ledger.service.MonthlyReconciliationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/ledger")
public class LedgerController {

    private final LedgerVerificationService ledgerVerificationService;
    private final MonthlyReconciliationService  monthlyReconciliationService;
    private final MonthlyBalanceSnapshotService monthlyBalanceSnapshotService;

    public LedgerController(LedgerVerificationService ledgerVerificationService,
                            MonthlyReconciliationService monthlyReconciliationService,
                            MonthlyBalanceSnapshotService monthlyBalanceSnapshotService) {
        this.ledgerVerificationService = ledgerVerificationService;
        this.monthlyReconciliationService = monthlyReconciliationService;
        this.monthlyBalanceSnapshotService = monthlyBalanceSnapshotService;
    }

    @GetMapping("/verification")
    public ResponseEntity<List<LedgerVerificationResponse>> verifyLedger() {
        return ResponseEntity.ok(ledgerVerificationService.verifyLedger());
    }

    @GetMapping("/reconciliation")
    public ResponseEntity<List<MonthlyReconciliationResponse>> reconcileMonthly(
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month
    ) {
        return ResponseEntity.ok(monthlyReconciliationService.reconcileMonthly(year, month));
    }

    @PostMapping("/snapshots")
    public ResponseEntity<List<MonthlyBalanceSnapshotResponse>> createMonthlySnapshots(
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month
    ) {
        return ResponseEntity.ok(monthlyBalanceSnapshotService.createMonthlySnapshots(year, month));
    }

    @GetMapping("/snapshots")
    public ResponseEntity<List<MonthlyBalanceSnapshotResponse>> getMonthlySnapshots(
            @RequestParam("year") Integer year,
            @RequestParam("month") Integer month
    ) {
        return ResponseEntity.ok(monthlyBalanceSnapshotService.getMonthlySnapshots(year, month));
    }
}
