package com.jinningxian.ledger.repository;

import com.jinningxian.ledger.entity.HeldBalance;
import com.jinningxian.ledger.enums.HeldBalanceStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface HeldBalanceRepository extends JpaRepository<HeldBalance, UUID> {

    List<HeldBalance> findAllBySenderAccountIdAndStatus(
            Long senderAccountId, HeldBalanceStatus status);

    List<HeldBalance> findAllBySenderAccountIdAndSenderCurrencyCodeAndStatus(
            Long senderAccountId, String senderCurrencyCode, HeldBalanceStatus status);
}
