package com.mpei.expensesplitter.controller;

import com.mpei.expensesplitter.dto.ApiDtos.AddParticipantRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateExpenseRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateGroupRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateSettlementRequest;
import com.mpei.expensesplitter.dto.ApiDtos.ExpenseDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupBalanceDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupDetailDto;
import com.mpei.expensesplitter.dto.ApiDtos.GroupSummaryDto;
import com.mpei.expensesplitter.dto.ApiDtos.HealthResponse;
import com.mpei.expensesplitter.dto.ApiDtos.ParticipantDto;
import com.mpei.expensesplitter.dto.ApiDtos.SettlementDto;
import com.mpei.expensesplitter.service.GroupService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("UP");
    }

    @GetMapping("/groups")
    public List<GroupSummaryDto> listGroups() {
        return groupService.listGroups();
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.CREATED)
    public GroupDetailDto createGroup(@Valid @RequestBody CreateGroupRequest request) {
        return groupService.createGroup(request);
    }

    @GetMapping("/groups/{id}")
    public GroupDetailDto getGroup(@PathVariable Long id) {
        return groupService.getGroup(id);
    }

    @DeleteMapping("/groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGroup(@PathVariable Long id) {
        groupService.deleteGroup(id);
    }

    @PostMapping("/groups/{id}/participants")
    @ResponseStatus(HttpStatus.CREATED)
    public ParticipantDto addParticipant(
            @PathVariable Long id,
            @Valid @RequestBody AddParticipantRequest request) {
        return groupService.addParticipant(id, request);
    }

    @PostMapping("/groups/{id}/expenses")
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseDto addExpense(
            @PathVariable Long id,
            @Valid @RequestBody CreateExpenseRequest request) {
        return groupService.addExpense(id, request);
    }

    @DeleteMapping("/groups/{id}/expenses/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(@PathVariable Long id, @PathVariable Long expenseId) {
        groupService.deleteExpense(id, expenseId);
    }

    @PostMapping("/groups/{id}/settlements")
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementDto addSettlement(
            @PathVariable Long id,
            @Valid @RequestBody CreateSettlementRequest request) {
        return groupService.addSettlement(id, request);
    }

    @GetMapping("/groups/{id}/balances")
    public GroupBalanceDto getBalances(@PathVariable Long id) {
        return groupService.getGroupBalances(id);
    }
}
