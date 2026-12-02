package com.mpei.expensesplitter.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "expenses")
public class ExpenseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private GroupEntity group;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payer_id", nullable = false)
    private ParticipantEntity payer;

    @ManyToMany
    @JoinTable(
            name = "expense_participants",
            joinColumns = @JoinColumn(name = "expense_id"),
            inverseJoinColumns = @JoinColumn(name = "participant_id")
    )
    @OrderBy("id ASC")
    private Set<ParticipantEntity> splitAmong = new LinkedHashSet<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public ExpenseEntity() {
    }

    public ExpenseEntity(
            GroupEntity group,
            String title,
            BigDecimal amount,
            ParticipantEntity payer,
            Set<ParticipantEntity> splitAmong) {
        this.group = group;
        this.title = title;
        this.amount = amount;
        this.payer = payer;
        this.splitAmong = splitAmong != null ? new LinkedHashSet<>(splitAmong) : new LinkedHashSet<>();
        this.createdAt = Instant.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public GroupEntity getGroup() {
        return group;
    }

    public void setGroup(GroupEntity group) {
        this.group = group;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public ParticipantEntity getPayer() {
        return payer;
    }

    public void setPayer(ParticipantEntity payer) {
        this.payer = payer;
    }

    public Set<ParticipantEntity> getSplitAmong() {
        return splitAmong;
    }

    public void setSplitAmong(Set<ParticipantEntity> splitAmong) {
        this.splitAmong = splitAmong;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
