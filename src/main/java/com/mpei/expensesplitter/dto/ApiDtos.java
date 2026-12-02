package com.mpei.expensesplitter.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Container for all REST API request and response record DTOs.
 */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record HealthResponse(String status) {
    }

    public record CreateGroupRequest(
            @NotBlank(message = "Group name must not be blank")
            @Size(max = 120, message = "Group name must be at most 120 characters")
            String name,
            @Size(max = 10, message = "Currency must be at most 10 characters")
            String currency,
            @NotEmpty(message = "Group must have at least one participant")
            List<@NotBlank(message = "Participant name must not be blank")
                    @Size(max = 100, message = "Participant name must be at most 100 characters") String> participants
    ) {
    }

    public record AddParticipantRequest(
            @NotBlank(message = "Participant name must not be blank")
            @Size(max = 100, message = "Participant name must be at most 100 characters")
            String name
    ) {
    }

    public record CreateExpenseRequest(
            @NotBlank(message = "Expense title must not be blank")
            @Size(max = 200, message = "Expense title must be at most 200 characters")
            String title,
            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be greater than 0")
            @Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places")
            BigDecimal amount,
            @NotNull(message = "Payer ID is required")
            Long payerId,
            @NotEmpty(message = "At least one participant must be selected")
            List<@NotNull(message = "Participant ID must not be null") Long> participantIds
    ) {
    }

    public record CreateSettlementRequest(
            @NotNull(message = "Sender participant ID is required")
            Long fromParticipantId,
            @NotNull(message = "Receiver participant ID is required")
            Long toParticipantId,
            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be greater than 0")
            @Digits(integer = 15, fraction = 2, message = "Amount must have at most 2 decimal places")
            BigDecimal amount
    ) {
    }

    public record ParticipantDto(Long id, String name) {
    }

    public record ExpenseDto(
            Long id,
            String title,
            BigDecimal amount,
            Long payerId,
            String payerName,
            List<ParticipantDto> splitAmong,
            Instant createdAt
    ) {
    }

    public record SettlementDto(
            Long id,
            Long fromParticipantId,
            String fromParticipantName,
            Long toParticipantId,
            String toParticipantName,
            BigDecimal amount,
            Instant createdAt
    ) {
    }

    public record GroupSummaryDto(
            Long id,
            String name,
            String currency,
            int participantsCount,
            BigDecimal totalSpent,
            Instant createdAt
    ) {
    }

    public record GroupDetailDto(
            Long id,
            String name,
            String currency,
            Instant createdAt,
            List<ParticipantDto> participants,
            List<ExpenseDto> expenses,
            List<SettlementDto> settlements
    ) {
    }

    public record ParticipantBalanceDto(
            Long participantId,
            String participantName,
            BigDecimal paid,
            BigDecimal owed,
            BigDecimal balance
    ) {
    }

    public record TransferDto(
            Long fromParticipantId,
            String fromParticipantName,
            Long toParticipantId,
            String toParticipantName,
            BigDecimal amount
    ) {
    }

    public record GroupBalanceDto(
            Long groupId,
            String currency,
            BigDecimal totalSpent,
            List<ParticipantBalanceDto> balances,
            List<TransferDto> transfers
    ) {
    }

    public record ErrorResponse(String error, Instant timestamp) {
    }
}
