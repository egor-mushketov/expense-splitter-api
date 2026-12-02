package com.mpei.expensesplitter.service;

import com.mpei.expensesplitter.dto.ApiDtos.ParticipantBalanceDto;
import com.mpei.expensesplitter.dto.ApiDtos.TransferDto;
import com.mpei.expensesplitter.service.DebtCalculator.CalculationResult;
import com.mpei.expensesplitter.service.DebtCalculator.ExpenseInput;
import com.mpei.expensesplitter.service.DebtCalculator.ParticipantInput;
import com.mpei.expensesplitter.service.DebtCalculator.SettlementInput;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DebtCalculatorTest {

    private final DebtCalculator calculator = new DebtCalculator();

    @Test
    void equalSplitAcrossAllParticipants() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(1L, "Анна"),
                new ParticipantInput(2L, "Иван"),
                new ParticipantInput(3L, "Дмитрий")
        );
        List<ExpenseInput> expenses = List.of(
                new ExpenseInput(1L, new BigDecimal("300.00"), List.of(1L, 2L, 3L))
        );

        CalculationResult result = calculator.calculate(participants, expenses, List.of());

        assertThat(result.totalSpent()).isEqualByComparingTo("300.00");
        Map<Long, ParticipantBalanceDto> byId = indexBalances(result.balances());
        assertThat(byId.get(1L).paid()).isEqualByComparingTo("300.00");
        assertThat(byId.get(1L).owed()).isEqualByComparingTo("100.00");
        assertThat(byId.get(1L).balance()).isEqualByComparingTo("200.00");
        assertThat(byId.get(2L).balance()).isEqualByComparingTo("-100.00");
        assertThat(byId.get(3L).balance()).isEqualByComparingTo("-100.00");
        assertZeroSum(result.balances());

        assertThat(result.transfers()).containsExactly(
                new TransferDto(2L, "Иван", 1L, "Анна", new BigDecimal("100.00")),
                new TransferDto(3L, "Дмитрий", 1L, "Анна", new BigDecimal("100.00"))
        );
    }

    @Test
    void splitWithRemainderCentsAssignsExtraCentByAscendingIdAndKeepsZeroSum() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(30L, "Сергей"),
                new ParticipantInput(10L, "Анна"),
                new ParticipantInput(20L, "Иван")
        );
        List<ExpenseInput> expenses = List.of(
                new ExpenseInput(10L, new BigDecimal("100.00"), List.of(30L, 20L, 10L)),
                new ExpenseInput(20L, new BigDecimal("20.00"), List.of(30L, 20L, 10L))
        );

        CalculationResult result = calculator.calculate(participants, expenses, List.of());

        assertThat(result.totalSpent()).isEqualByComparingTo("120.00");
        Map<Long, ParticipantBalanceDto> byId = indexBalances(result.balances());
        // 100.00 / 3 -> 33.34 (id 10), 33.33 (id 20), 33.33 (id 30)
        // 20.00 / 3 -> 6.67 (id 10), 6.67 (id 20), 6.66 (id 30)
        assertThat(byId.get(10L).owed()).isEqualByComparingTo("40.01");
        assertThat(byId.get(20L).owed()).isEqualByComparingTo("40.00");
        assertThat(byId.get(30L).owed()).isEqualByComparingTo("39.99");

        assertThat(byId.get(10L).balance()).isEqualByComparingTo("59.99");
        assertThat(byId.get(20L).balance()).isEqualByComparingTo("-20.00");
        assertThat(byId.get(30L).balance()).isEqualByComparingTo("-39.99");
        assertZeroSum(result.balances());

        assertThat(result.transfers()).containsExactly(
                new TransferDto(30L, "Сергей", 10L, "Анна", new BigDecimal("39.99")),
                new TransferDto(20L, "Иван", 10L, "Анна", new BigDecimal("20.00"))
        );
    }

    @Test
    void partialParticipationExcludingPayer() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(1L, "Анна"),
                new ParticipantInput(2L, "Иван"),
                new ParticipantInput(3L, "Дмитрий")
        );
        List<ExpenseInput> expenses = List.of(
                new ExpenseInput(1L, new BigDecimal("1000.00"), List.of(2L, 3L))
        );

        CalculationResult result = calculator.calculate(participants, expenses, List.of());

        Map<Long, ParticipantBalanceDto> byId = indexBalances(result.balances());
        assertThat(byId.get(1L).paid()).isEqualByComparingTo("1000.00");
        assertThat(byId.get(1L).owed()).isEqualByComparingTo("0.00");
        assertThat(byId.get(1L).balance()).isEqualByComparingTo("1000.00");
        assertThat(byId.get(2L).balance()).isEqualByComparingTo("-500.00");
        assertThat(byId.get(3L).balance()).isEqualByComparingTo("-500.00");
        assertZeroSum(result.balances());
    }

    @Test
    void partialAndFullSettlementsReduceAndZeroBalances() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(1L, "Анна"),
                new ParticipantInput(2L, "Иван")
        );
        List<ExpenseInput> expenses = List.of(
                new ExpenseInput(1L, new BigDecimal("1000.00"), List.of(1L, 2L))
        );

        CalculationResult partial = calculator.calculate(
                participants,
                expenses,
                List.of(new SettlementInput(2L, 1L, new BigDecimal("300.00")))
        );

        Map<Long, ParticipantBalanceDto> partialById = indexBalances(partial.balances());
        assertThat(partialById.get(1L).balance()).isEqualByComparingTo("200.00");
        assertThat(partialById.get(2L).balance()).isEqualByComparingTo("-200.00");
        assertThat(partial.transfers()).containsExactly(
                new TransferDto(2L, "Иван", 1L, "Анна", new BigDecimal("200.00"))
        );

        CalculationResult settled = calculator.calculate(
                participants,
                expenses,
                List.of(
                        new SettlementInput(2L, 1L, new BigDecimal("300.00")),
                        new SettlementInput(2L, 1L, new BigDecimal("200.00"))
                )
        );

        Map<Long, ParticipantBalanceDto> settledById = indexBalances(settled.balances());
        assertThat(settledById.get(1L).balance()).isEqualByComparingTo("0.00");
        assertThat(settledById.get(2L).balance()).isEqualByComparingTo("0.00");
        assertThat(settled.transfers()).isEmpty();
    }

    @Test
    void emptyExpensesProduceZeroBalancesAndNoTransfers() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(1L, "Анна"),
                new ParticipantInput(2L, "Иван")
        );

        CalculationResult result = calculator.calculate(participants, List.of(), List.of());

        assertThat(result.totalSpent()).isEqualByComparingTo("0.00");
        assertThat(result.balances()).hasSize(2);
        assertThat(result.balances()).allSatisfy(b -> {
            assertThat(b.paid()).isEqualByComparingTo("0.00");
            assertThat(b.owed()).isEqualByComparingTo("0.00");
            assertThat(b.balance()).isEqualByComparingTo("0.00");
        });
        assertThat(result.transfers()).isEmpty();
    }

    @Test
    void complexFourParticipantNettingMatchesGreedyAlgorithm() {
        List<ParticipantInput> participants = List.of(
                new ParticipantInput(1L, "Анна"),
                new ParticipantInput(2L, "Борис"),
                new ParticipantInput(3L, "Вера"),
                new ParticipantInput(4L, "Глеб")
        );
        // Анна paid 1200 for all 4 (300 each) -> Анна +900, others -300
        // Борис paid 600 for Борис, Вера, Глеб (200 each) -> Борис +400, Вера -200, Глеб -200
        // Вера paid 400 for Анна and Вера (200 each) -> Анна -200, Вера +200
        // Net balances:
        // Анна (1): 1200 - (300 + 200) = +700.00
        // Борис (2): 600 - (300 + 200) = +100.00
        // Вера (3): 400 - (300 + 200 + 200) = -300.00
        // Глеб (4): 0 - (300 + 200) = -500.00
        List<ExpenseInput> expenses = List.of(
                new ExpenseInput(1L, new BigDecimal("1200.00"), List.of(1L, 2L, 3L, 4L)),
                new ExpenseInput(2L, new BigDecimal("600.00"), List.of(2L, 3L, 4L)),
                new ExpenseInput(3L, new BigDecimal("400.00"), List.of(1L, 3L))
        );

        CalculationResult result = calculator.calculate(participants, expenses, List.of());

        assertThat(result.totalSpent()).isEqualByComparingTo("2200.00");
        Map<Long, ParticipantBalanceDto> byId = indexBalances(result.balances());
        assertThat(byId.get(1L).balance()).isEqualByComparingTo("700.00");
        assertThat(byId.get(2L).balance()).isEqualByComparingTo("100.00");
        assertThat(byId.get(3L).balance()).isEqualByComparingTo("-300.00");
        assertThat(byId.get(4L).balance()).isEqualByComparingTo("-500.00");
        assertZeroSum(result.balances());

        // Greedy steps:
        // 1) max debtor Глеб (-500) -> max creditor Анна (+700): 500.00 (Анна left +200)
        // 2) max debtor Вера (-300) -> max creditor Анна (+200): 200.00 (Вера left -100)
        // 3) max debtor Вера (-100) -> max creditor Борис (+100): 100.00 (all settled)
        assertThat(result.transfers()).containsExactly(
                new TransferDto(4L, "Глеб", 1L, "Анна", new BigDecimal("500.00")),
                new TransferDto(3L, "Вера", 1L, "Анна", new BigDecimal("200.00")),
                new TransferDto(3L, "Вера", 2L, "Борис", new BigDecimal("100.00"))
        );

        // Applying suggested transfers must zero every balance
        List<SettlementInput> applied = result.transfers().stream()
                .map(t -> new SettlementInput(t.fromParticipantId(), t.toParticipantId(), t.amount()))
                .toList();
        CalculationResult afterSettlement = calculator.calculate(participants, expenses, applied);
        assertThat(afterSettlement.transfers()).isEmpty();
        assertThat(afterSettlement.balances()).allSatisfy(
                b -> assertThat(b.balance()).isEqualByComparingTo("0.00")
        );
    }

    private static Map<Long, ParticipantBalanceDto> indexBalances(List<ParticipantBalanceDto> balances) {
        return balances.stream()
                .collect(Collectors.toMap(ParticipantBalanceDto::participantId, Function.identity()));
    }

    private static void assertZeroSum(List<ParticipantBalanceDto> balances) {
        BigDecimal sum = balances.stream()
                .map(ParticipantBalanceDto::balance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo("0.00");
    }
}
