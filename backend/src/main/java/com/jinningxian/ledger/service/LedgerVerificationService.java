package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.LedgerVerificationResponse;
import com.jinningxian.ledger.projection.LedgerVerificationProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class LedgerVerificationService {

    private final AccountBalanceRepository accountBalanceRepository;

    public LedgerVerificationService(AccountBalanceRepository accountBalanceRepository) {
        this.accountBalanceRepository = accountBalanceRepository;
    }

    @Transactional(readOnly = true)
    public List<LedgerVerificationResponse> verifyLedger() {
        return accountBalanceRepository.verifyLedger()
                .stream()
                .map(this::calculateDiscrepancy)
                .toList();
    }

    private LedgerVerificationResponse calculateDiscrepancy(LedgerVerificationProjection projection) {
        LedgerVerificationResponse ledgerVerificationResponse = new LedgerVerificationResponse();

        ledgerVerificationResponse.setAccountId(projection.getAccountId());
        ledgerVerificationResponse.setCurrencyCode(projection.getCurrencyCode());
        ledgerVerificationResponse.setOpeningBalance(projection.getOpeningBalance());

        ledgerVerificationResponse.setTotalHeld(projection.getTotalHeld());
        ledgerVerificationResponse.setTotalOutgoing(projection.getTotalOutgoing());
        ledgerVerificationResponse.setTotalIncoming(projection.getTotalIncoming());

        ledgerVerificationResponse.setAvailableBalance(projection.getAvailableBalance());
        ledgerVerificationResponse.setLedgerBalance(projection.getLedgerBalance());

        ledgerVerificationResponse.setExpectedLedgerBalance(projection.getExpectedLedgerBalance());
        ledgerVerificationResponse.setExpectedAvailableBalance(projection.getExpectedAvailableBalance());

        BigDecimal ledgerDiscrepancy = projection.getLedgerBalance().subtract(projection.getExpectedLedgerBalance());

        BigDecimal availableDiscrepancy = projection.getAvailableBalance().subtract(projection.getExpectedAvailableBalance());

        ledgerVerificationResponse.setLedgerDiscrepancy(ledgerDiscrepancy);
        ledgerVerificationResponse.setAvailableDiscrepancy(availableDiscrepancy);

        boolean consistent = ledgerDiscrepancy.compareTo(BigDecimal.ZERO) == 0
                && availableDiscrepancy.compareTo(BigDecimal.ZERO) == 0;

        ledgerVerificationResponse.setConsistent(consistent);

        return ledgerVerificationResponse;
    }
}
