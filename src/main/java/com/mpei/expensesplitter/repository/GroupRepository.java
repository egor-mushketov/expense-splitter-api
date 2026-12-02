package com.mpei.expensesplitter.repository;

import com.mpei.expensesplitter.entity.GroupEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupRepository extends JpaRepository<GroupEntity, Long> {
}
