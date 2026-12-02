package com.mpei.expensesplitter.repository;

import com.mpei.expensesplitter.entity.ExpenseEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRepository extends JpaRepository<ExpenseEntity, Long> {
}
