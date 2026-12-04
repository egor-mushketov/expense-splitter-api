package com.mpei.expensesplitter.service;

import com.mpei.expensesplitter.dto.ApiDtos;
import com.mpei.expensesplitter.dto.ApiDtos.AddParticipantRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateExpenseRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateGroupRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateSettlementRequest;
import com.mpei.expensesplitter.dto.ApiDtos.ExpenseDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupBalanceDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupDetailDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupSummaryDto;
import com.mpei.expensesplitter.dto.ApiDtos.ParticipantDto;
import com.mpei.expensesplitter.dto.ApiDtos.SettlementDto;
import com.mpei.expensesplitter.entity.ExpenseEntity;
import com.mpei.expensesplitter.entity.GroupEntity;
import com.mpei.expensesplitter.entity.ParticipantEntity;
import com.mpei.expensesplitter.entity.SettlementEntity;
import com.mpei.expensesplitter.exception.ApiException;
import com.mpei.expensesplitter.repository.ExpenseRepository;
import com.mpei.expensesplitter.repository.GroupRepository;
import com.mpei.expensesplitter.repository.ParticipantRepository;
import com.mpei.expensesplitter.repository.SettlementRepository;
import com.mpei.expensesplitter.service.DebtCalculator.CalculationResult;
import com.mpei.expensesplitter.service.DebtCalculator.ExpenseInput;
import com.mpei.expensesplitter.service.DebtCalculator.ParticipantInput;
import com.mpei.expensesplitter.service.DebtCalculator.SettlementInput;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class GroupService {

    private static final Pattern PARTICIPANT_NAME_REGEX = Pattern.compile(ApiDtos.PARTICIPANT_NAME_PATTERN);
    private static final BigDecimal MIN_AMOUNT = new BigDecimal(ApiDtos.MIN_AMOUNT);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal(ApiDtos.MAX_AMOUNT);

    private final GroupRepository groupRepository;
    private final ParticipantRepository participantRepository;
    private final ExpenseRepository expenseRepository;
    private final SettlementRepository settlementRepository;
    private final DebtCalculator debtCalculator = new DebtCalculator();

    public GroupService(
            GroupRepository groupRepository,
            ParticipantRepository participantRepository,
            ExpenseRepository expenseRepository,
            SettlementRepository settlementRepository) {
        this.groupRepository = groupRepository;
        this.participantRepository = participantRepository;
        this.expenseRepository = expenseRepository;
        this.settlementRepository = settlementRepository;
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryDto> listGroups() {
        return groupRepository.findAll(Sort.by(Sort.Direction.ASC, "id")).stream()
                .map(this::toSummaryDto)
                .toList();
    }

    @Transactional
    public GroupDetailDto createGroup(CreateGroupRequest request) {
        String name = normalizeText(request.name(), "Group name", ApiDtos.GROUP_NAME_MAX_LENGTH);
        String currency = (request.currency() == null || request.currency().isBlank())
                ? "RUB"
                : request.currency().trim();
        if (request.participants() == null || request.participants().isEmpty()) {
            throw ApiException.badRequest("Group must have at least one participant");
        }

        Set<String> seenNames = new HashSet<>();
        GroupEntity group = new GroupEntity(name, currency);

        for (String rawParticipant : request.participants()) {
            String participantName = normalizeParticipantName(rawParticipant);
            String key = participantName.toLowerCase(Locale.ROOT);
            if (!seenNames.add(key)) {
                throw ApiException.badRequest("Duplicate participant name: " + participantName);
            }
            group.getParticipants().add(new ParticipantEntity(group, participantName));
        }

        GroupEntity saved = groupRepository.saveAndFlush(group);
        return toDetailDto(saved);
    }

    @Transactional(readOnly = true)
    public GroupDetailDto getGroup(Long groupId) {
        return toDetailDto(findGroupOrThrow(groupId));
    }

    @Transactional
    public void deleteGroup(Long groupId) {
        GroupEntity group = findGroupOrThrow(groupId);
        // Delete child settlements and expense join links before participants to satisfy FK constraints.
        group.getSettlements().clear();
        group.getExpenses().forEach(expense -> expense.getSplitAmong().clear());
        group.getExpenses().clear();
        groupRepository.flush();
        groupRepository.delete(group);
    }

    @Transactional
    public ParticipantDto addParticipant(Long groupId, AddParticipantRequest request) {
        GroupEntity group = findGroupOrThrow(groupId);
        String name = normalizeParticipantName(request.name());
        String normalized = name.toLowerCase(Locale.ROOT);

        boolean duplicate = group.getParticipants().stream()
                .anyMatch(p -> p.getName().trim().toLowerCase(Locale.ROOT).equals(normalized));
        if (duplicate) {
            throw ApiException.badRequest("Participant already exists in group: " + name);
        }

        ParticipantEntity participant = participantRepository.saveAndFlush(new ParticipantEntity(group, name));
        group.getParticipants().add(participant);
        return toParticipantDto(participant);
    }

    @Transactional
    public ExpenseDto addExpense(Long groupId, CreateExpenseRequest request) {
        GroupEntity group = findGroupOrThrow(groupId);
        String title = normalizeText(request.title(), "Expense title", ApiDtos.EXPENSE_TITLE_MAX_LENGTH);
        BigDecimal amount = normalizePositiveAmount(request.amount());

        Map<Long, ParticipantEntity> participantsById = indexParticipants(group);
        ParticipantEntity payer = participantsById.get(request.payerId());
        if (payer == null) {
            throw ApiException.badRequest("Payer does not belong to group: " + request.payerId());
        }

        Set<ParticipantEntity> splitAmong = new LinkedHashSet<>();
        for (Long participantId : request.participantIds()) {
            ParticipantEntity participant = participantsById.get(participantId);
            if (participant == null) {
                throw ApiException.badRequest("Participant does not belong to group: " + participantId);
            }
            splitAmong.add(participant);
        }

        ExpenseEntity expense = expenseRepository.saveAndFlush(
                new ExpenseEntity(group, title, amount, payer, splitAmong)
        );
        group.getExpenses().add(expense);
        return toExpenseDto(expense);
    }

    @Transactional
    public void deleteExpense(Long groupId, Long expenseId) {
        GroupEntity group = findGroupOrThrow(groupId);
        ExpenseEntity expense = group.getExpenses().stream()
                .filter(e -> e.getId().equals(expenseId))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Expense not found: " + expenseId));

        expense.getSplitAmong().clear();
        group.getExpenses().remove(expense);
        groupRepository.flush();
    }

    @Transactional
    public SettlementDto addSettlement(Long groupId, CreateSettlementRequest request) {
        GroupEntity group = findGroupOrThrow(groupId);
        if (request.fromParticipantId().equals(request.toParticipantId())) {
            throw ApiException.badRequest("Sender and receiver must be different participants");
        }

        BigDecimal amount = normalizePositiveAmount(request.amount());
        Map<Long, ParticipantEntity> participantsById = indexParticipants(group);

        ParticipantEntity from = participantsById.get(request.fromParticipantId());
        if (from == null) {
            throw ApiException.badRequest("Sender participant does not belong to group: " + request.fromParticipantId());
        }

        ParticipantEntity to = participantsById.get(request.toParticipantId());
        if (to == null) {
            throw ApiException.badRequest("Receiver participant does not belong to group: " + request.toParticipantId());
        }

        SettlementEntity settlement = settlementRepository.saveAndFlush(
                new SettlementEntity(group, from, to, amount)
        );
        group.getSettlements().add(settlement);
        return toSettlementDto(settlement);
    }

    @Transactional(readOnly = true)
    public GroupBalanceDto getGroupBalances(Long groupId) {
        GroupEntity group = findGroupOrThrow(groupId);

        List<ParticipantInput> participantInputs = group.getParticipants().stream()
                .map(p -> new ParticipantInput(p.getId(), p.getName()))
                .toList();

        List<ExpenseInput> expenseInputs = group.getExpenses().stream()
                .map(e -> new ExpenseInput(
                        e.getPayer().getId(),
                        e.getAmount(),
                        e.getSplitAmong().stream().map(ParticipantEntity::getId).toList()
                ))
                .toList();

        List<SettlementInput> settlementInputs = group.getSettlements().stream()
                .map(s -> new SettlementInput(
                        s.getFromParticipant().getId(),
                        s.getToParticipant().getId(),
                        s.getAmount()
                ))
                .toList();

        CalculationResult result = debtCalculator.calculate(participantInputs, expenseInputs, settlementInputs);
        return new GroupBalanceDto(
                group.getId(),
                group.getCurrency(),
                result.totalSpent(),
                result.balances(),
                result.transfers()
        );
    }

    private GroupEntity findGroupOrThrow(Long groupId) {
        return groupRepository.findById(groupId)
                .orElseThrow(() -> ApiException.notFound("Group not found: " + groupId));
    }

    private Map<Long, ParticipantEntity> indexParticipants(GroupEntity group) {
        return group.getParticipants().stream()
                .collect(Collectors.toMap(ParticipantEntity::getId, Function.identity()));
    }

    private static String normalizeText(String value, String fieldLabel, int maxLength) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest(fieldLabel + " must not be blank");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw ApiException.badRequest(fieldLabel + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    private static String normalizeParticipantName(String value) {
        String trimmed = normalizeText(value, "Participant name", ApiDtos.PARTICIPANT_NAME_MAX_LENGTH);
        if (!PARTICIPANT_NAME_REGEX.matcher(trimmed).matches()) {
            throw ApiException.badRequest("Participant name must contain at least one letter or digit");
        }
        return trimmed;
    }

    private static BigDecimal normalizePositiveAmount(BigDecimal rawAmount) {
        if (rawAmount == null) {
            throw ApiException.badRequest("Amount is required");
        }
        BigDecimal stripped = rawAmount.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw ApiException.badRequest("Amount must have at most 2 decimal places");
        }
        BigDecimal scaled = rawAmount.setScale(2, RoundingMode.UNNECESSARY);
        if (scaled.compareTo(MIN_AMOUNT) < 0) {
            throw ApiException.badRequest("Amount must be greater than 0");
        }
        if (scaled.compareTo(MAX_AMOUNT) > 0) {
            throw ApiException.badRequest("Amount must not exceed " + ApiDtos.MAX_AMOUNT);
        }
        return scaled;
    }

    private GroupSummaryDto toSummaryDto(GroupEntity group) {
        BigDecimal totalSpent = group.getExpenses().stream()
                .map(ExpenseEntity::getAmount)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY), BigDecimal::add);

        return new GroupSummaryDto(
                group.getId(),
                group.getName(),
                group.getCurrency(),
                group.getParticipants().size(),
                totalSpent,
                group.getCreatedAt()
        );
    }

    private GroupDetailDto toDetailDto(GroupEntity group) {
        List<ParticipantDto> participants = group.getParticipants().stream()
                .sorted(Comparator.comparing(ParticipantEntity::getId))
                .map(this::toParticipantDto)
                .toList();

        List<ExpenseDto> expenses = group.getExpenses().stream()
                .sorted(Comparator.comparing(ExpenseEntity::getId))
                .map(this::toExpenseDto)
                .toList();

        List<SettlementDto> settlements = group.getSettlements().stream()
                .sorted(Comparator.comparing(SettlementEntity::getId))
                .map(this::toSettlementDto)
                .toList();

        return new GroupDetailDto(
                group.getId(),
                group.getName(),
                group.getCurrency(),
                group.getCreatedAt(),
                participants,
                expenses,
                settlements
        );
    }

    private ParticipantDto toParticipantDto(ParticipantEntity participant) {
        return new ParticipantDto(participant.getId(), participant.getName());
    }

    private ExpenseDto toExpenseDto(ExpenseEntity expense) {
        List<ParticipantDto> splitAmong = expense.getSplitAmong().stream()
                .sorted(Comparator.comparing(ParticipantEntity::getId))
                .map(this::toParticipantDto)
                .toList();

        return new ExpenseDto(
                expense.getId(),
                expense.getTitle(),
                expense.getAmount(),
                expense.getPayer().getId(),
                expense.getPayer().getName(),
                splitAmong,
                expense.getCreatedAt()
        );
    }

    private SettlementDto toSettlementDto(SettlementEntity settlement) {
        return new SettlementDto(
                settlement.getId(),
                settlement.getFromParticipant().getId(),
                settlement.getFromParticipant().getName(),
                settlement.getToParticipant().getId(),
                settlement.getToParticipant().getName(),
                settlement.getAmount(),
                settlement.getCreatedAt()
        );
    }
}
