package com.mpei.expensesplitter.config;

import com.mpei.expensesplitter.dto.ApiDtos.CreateExpenseRequest;
import com.mpei.expensesplitter.dto.ApiDtos.CreateGroupRequest;
import com.mpei.expensesplitter.dto.ApiDtos.GroupDetailDto;
import com.mpei.expensesplitter.repository.GroupRepository;
import com.mpei.expensesplitter.service.GroupService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataLoader implements CommandLineRunner {

    private final GroupRepository groupRepository;
    private final GroupService groupService;

    public DemoDataLoader(GroupRepository groupRepository, GroupService groupService) {
        this.groupRepository = groupRepository;
        this.groupService = groupService;
    }

    @Override
    public void run(String... args) {
        if (groupRepository.count() > 0) {
            return;
        }

        GroupDetailDto group = groupService.createGroup(new CreateGroupRequest(
                "Поездка в горы",
                "RUB",
                List.of("Анна", "Иван", "Дмитрий")
        ));

        Long annaId = group.participants().get(0).id();
        Long ivanId = group.participants().get(1).id();
        Long dmitryId = group.participants().get(2).id();
        List<Long> allIds = List.of(annaId, ivanId, dmitryId);

        groupService.addExpense(group.id(), new CreateExpenseRequest(
                "Домик",
                new BigDecimal("9000.00"),
                annaId,
                allIds
        ));

        groupService.addExpense(group.id(), new CreateExpenseRequest(
                "Продукты",
                new BigDecimal("3000.00"),
                ivanId,
                allIds
        ));

        groupService.addExpense(group.id(), new CreateExpenseRequest(
                "Снаряжение",
                new BigDecimal("1000.00"),
                dmitryId,
                List.of(ivanId, dmitryId)
        ));
    }
}
