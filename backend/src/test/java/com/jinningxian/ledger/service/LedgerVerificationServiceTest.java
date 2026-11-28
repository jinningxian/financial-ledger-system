package com.jinningxian.ledger.service;

import com.jinningxian.ledger.dto.LedgerVerificationResponse;
import com.jinningxian.ledger.projection.LedgerVerificationProjection;
import com.jinningxian.ledger.repository.AccountBalanceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LedgerVerificationServiceTest {

    @Mock
    private AccountBalanceRepository accountBalanceRepository;

    @InjectMocks
    private LedgerVerificationService ledgerVerificationService;

    @Test
    void shouldReturnConsistentWhenBalancesMatch() {
        LedgerVerificationProjection projection = mock(LedgerVerificationProjection.class);

        when(projection.getLedgerBalance()).thenReturn(new BigDecimal("4500"));
        when(projection.getAvailableBalance()).thenReturn(new BigDecimal("4500"));
        when(projection.getExpectedAvailableBalance()).thenReturn(new BigDecimal("4500"));
        when(projection.getExpectedLedgerBalance()).thenReturn(new BigDecimal("4500"));

        when(accountBalanceRepository.verifyLedger()).thenReturn(List.of(projection));

        List<LedgerVerificationResponse> result = ledgerVerificationService.verifyLedger();

        assertEquals(1, result.size());

        LedgerVerificationResponse response = result.getFirst();

        assertTrue(response.isConsistent());

        assertEquals(0, response.getLedgerDiscrepancy().compareTo(BigDecimal.ZERO));

        assertEquals(0, response.getAvailableDiscrepancy().compareTo(BigDecimal.ZERO));

        verify(accountBalanceRepository).verifyLedger();

    }

    @Test
    void shouldDetectBalanceDiscrepancy() {

        LedgerVerificationProjection projection = mock(LedgerVerificationProjection.class);

        when(projection.getLedgerBalance()).thenReturn(new BigDecimal("4600"));
        when(projection.getAvailableBalance()).thenReturn(new BigDecimal("4600"));
        when(projection.getExpectedLedgerBalance()).thenReturn(new BigDecimal("4500"));
        when(projection.getExpectedAvailableBalance()).thenReturn(new BigDecimal("4500"));

        when(accountBalanceRepository.verifyLedger()).thenReturn(List.of(projection));

        List<LedgerVerificationResponse> result = ledgerVerificationService.verifyLedger();

        assertEquals(1, result.size());

        LedgerVerificationResponse response = result.getFirst();

        assertFalse(response.isConsistent());
        assertEquals(0, response.getLedgerDiscrepancy().compareTo(new BigDecimal("100")));
        assertEquals(0, response.getAvailableDiscrepancy().compareTo(new BigDecimal("100")));

        verify(accountBalanceRepository).verifyLedger();
    }

}
