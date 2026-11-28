package com.jinningxian.ledger.repository;

import com.jinningxian.ledger.entity.Transaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    List<Transaction> findBySenderAccountId(Long senderAccountId);
    List<Transaction> findByReceiverAccountId(Long receiverAccountId);
    List<Transaction> findBySenderAccountIdOrReceiverAccountIdOrderByCreatedAtDesc(
            Long senderAccountId, Long receiverAccountId);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tr FROM Transaction  tr WHERE tr.eventId = :eventId")
    Optional<Transaction> findByEventIdForUpdate(@Param("eventId") UUID eventId);

    Optional<Transaction> findByIdempotencyKey(UUID idempotencyKey);

    Optional<Transaction> findByOriginalEventId(UUID originalEventId);
}
