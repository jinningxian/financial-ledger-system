package com.jinningxian.ledger.repository;

import com.jinningxian.ledger.entity.MonthlyBalanceSnapshot;
import com.jinningxian.ledger.entity.MonthlyBalanceSnapshotId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MonthlyBalanceSnapshotRepository extends JpaRepository<MonthlyBalanceSnapshot, MonthlyBalanceSnapshotId> {
    List<MonthlyBalanceSnapshot> findAllById_SnapshotYearAndId_SnapshotMonth(
            Integer snapshotYear, Integer snapshotMonth);

    boolean existsById_SnapshotYearAndId_SnapshotMonth(Integer snapshotYear, Integer snapshotMonth);
}
