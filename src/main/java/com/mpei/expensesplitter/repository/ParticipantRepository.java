package com.mpei.expensesplitter.repository;

import com.mpei.expensesplitter.entity.ParticipantEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParticipantRepository extends JpaRepository<ParticipantEntity, Long> {
}
