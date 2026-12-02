package com.mpei.expensesplitter.repository;

import com.mpei.expensesplitter.entity.SettlementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementRepository extends JpaRepository<SettlementEntity, Long> {
}
