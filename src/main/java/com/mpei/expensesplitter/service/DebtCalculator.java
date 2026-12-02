package com.mpei.expensesplitter.service;

import com.mpei.expensesplitter.dto.ApiDtos.ParticipantBalanceDto;
import com.mpei.expensesplitter.dto.ApiDtos.TransferDto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Pure domain calculator for expense share splitting, participant balances,
 * and greedy debt settlement minimization.
 */
public class DebtCalculator {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

    public record ParticipantInput(Long id, String name) {
    }

    public record ExpenseInput(Long payerId, BigDecimal amount, List<Long> splitAmongParticipantIds) {
    }

    public record SettlementInput(Long fromParticipantId, Long toParticipantId, BigDecimal amount) {
    }

    public record CalculationResult(
            BigDecimal totalSpent,
            List<ParticipantBalanceDto> balances,
            List<TransferDto> transfers
    ) {
    }

    private record Party(Long id, String name, BigDecimal amount) {
    }

    public CalculationResult calculate(
            List<ParticipantInput> participants,
            List<ExpenseInput> expenses,
            List<SettlementInput> settlements) {
        List<ParticipantInput> sortedParticipants = participants.stream()
                .sorted(Comparator.comparing(ParticipantInput::id))
                .toList();

        Map<Long, ParticipantInput> participantById = new HashMap<>();
        Map<Long, BigDecimal> paidMap = new HashMap<>();
        Map<Long, BigDecimal> owedMap = new HashMap<>();
        Map<Long, BigDecimal> sentSettlementsMap = new HashMap<>();
        Map<Long, BigDecimal> receivedSettlementsMap = new HashMap<>();

        for (ParticipantInput participant : sortedParticipants) {
            if (participant.id() == null) {
                throw new IllegalArgumentException("Participant ID must not be null");
            }
            participantById.put(participant.id(), participant);
            paidMap.put(participant.id(), ZERO);
            owedMap.put(participant.id(), ZERO);
            sentSettlementsMap.put(participant.id(), ZERO);
            receivedSettlementsMap.put(participant.id(), ZERO);
        }

        BigDecimal totalSpent = ZERO;
        for (ExpenseInput expense : expenses) {
            BigDecimal amount = requirePositiveScaled(expense.amount(), "Expense amount");
            requireParticipant(participantById, expense.payerId(), "Payer");

            if (expense.splitAmongParticipantIds() == null || expense.splitAmongParticipantIds().isEmpty()) {
                throw new IllegalArgumentException("Expense must be split among at least one participant");
            }

            List<Long> splitIds = expense.splitAmongParticipantIds().stream()
                    .distinct()
                    .sorted()
                    .toList();
            for (Long splitId : splitIds) {
                requireParticipant(participantById, splitId, "Split participant");
            }

            totalSpent = totalSpent.add(amount);
            paidMap.merge(expense.payerId(), amount, BigDecimal::add);

            int count = splitIds.size();
            BigDecimal baseShare = amount.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
            BigDecimal remainder = amount.subtract(baseShare.multiply(BigDecimal.valueOf(count)));
            int remainderCents = remainder.movePointRight(2).intValueExact();

            for (int i = 0; i < count; i++) {
                BigDecimal share = i < remainderCents ? baseShare.add(ONE_CENT) : baseShare;
                owedMap.merge(splitIds.get(i), share, BigDecimal::add);
            }
        }

        for (SettlementInput settlement : settlements) {
            BigDecimal amount = requirePositiveScaled(settlement.amount(), "Settlement amount");
            requireParticipant(participantById, settlement.fromParticipantId(), "Settlement sender");
            requireParticipant(participantById, settlement.toParticipantId(), "Settlement receiver");
            if (settlement.fromParticipantId().equals(settlement.toParticipantId())) {
                throw new IllegalArgumentException("Settlement sender and receiver must be different");
            }

            sentSettlementsMap.merge(settlement.fromParticipantId(), amount, BigDecimal::add);
            receivedSettlementsMap.merge(settlement.toParticipantId(), amount, BigDecimal::add);
        }

        List<ParticipantBalanceDto> balances = new ArrayList<>(sortedParticipants.size());
        for (ParticipantInput participant : sortedParticipants) {
            Long id = participant.id();
            BigDecimal paid = paidMap.get(id);
            BigDecimal owed = owedMap.get(id);
            BigDecimal sent = sentSettlementsMap.get(id);
            BigDecimal received = receivedSettlementsMap.get(id);
            BigDecimal netBalance = paid.subtract(owed).add(sent).subtract(received);
            balances.add(new ParticipantBalanceDto(id, participant.name(), paid, owed, netBalance));
        }

        List<TransferDto> transfers = computeGreedyTransfers(balances);
        return new CalculationResult(totalSpent, balances, transfers);
    }

    private List<TransferDto> computeGreedyTransfers(List<ParticipantBalanceDto> balances) {
        Comparator<Party> maxAmountThenMinId = Comparator
                .comparing(Party::amount, Comparator.reverseOrder())
                .thenComparing(Party::id);

        PriorityQueue<Party> debtors = new PriorityQueue<>(maxAmountThenMinId);
        PriorityQueue<Party> creditors = new PriorityQueue<>(maxAmountThenMinId);

        for (ParticipantBalanceDto entry : balances) {
            int cmp = entry.balance().compareTo(ZERO);
            if (cmp < 0) {
                debtors.offer(new Party(entry.participantId(), entry.participantName(), entry.balance().negate()));
            } else if (cmp > 0) {
                creditors.offer(new Party(entry.participantId(), entry.participantName(), entry.balance()));
            }
        }

        List<TransferDto> transfers = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            Party debtor = debtors.poll();
            Party creditor = creditors.poll();

            BigDecimal transferAmount = debtor.amount().min(creditor.amount());
            transfers.add(new TransferDto(
                    debtor.id(),
                    debtor.name(),
                    creditor.id(),
                    creditor.name(),
                    transferAmount
            ));

            BigDecimal remainingDebt = debtor.amount().subtract(transferAmount);
            if (remainingDebt.compareTo(ZERO) > 0) {
                debtors.offer(new Party(debtor.id(), debtor.name(), remainingDebt));
            }

            BigDecimal remainingCredit = creditor.amount().subtract(transferAmount);
            if (remainingCredit.compareTo(ZERO) > 0) {
                creditors.offer(new Party(creditor.id(), creditor.name(), remainingCredit));
            }
        }

        return transfers;
    }

    private static BigDecimal requirePositiveScaled(BigDecimal value, String label) {
        if (value == null) {
            throw new IllegalArgumentException(label + " must not be null");
        }
        BigDecimal scaled = value.setScale(2, RoundingMode.UNNECESSARY);
        if (scaled.compareTo(ZERO) <= 0) {
            throw new IllegalArgumentException(label + " must be greater than 0");
        }
        return scaled;
    }

    private static void requireParticipant(
            Map<Long, ParticipantInput> participants,
            Long id,
            String role) {
        if (id == null || !participants.containsKey(id)) {
            throw new IllegalArgumentException(role + " not found in group: " + id);
        }
    }
}
