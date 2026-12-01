package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.test.support.JooreoTest;
import com.github.gpor0.jooreo.test.support.records.EmployeeRecord;
import com.github.gpor0.jooreo.test.support.repositories.EmployeeRepository;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.EnableWeld;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Relations to the same table, with two foreign keys (manager_id, mentor_id) between them.
 */
@EnableWeld
public class SelfReferenceEntityTest extends JooreoTest {

    @Inject
    EmployeeRepository employeeRepository;

    private UUID bossId;
    private UUID aliceId;

    private void populate() {
        bossId = create("Boss", null, null);
        aliceId = create("Alice", bossId, null);
        create("Bob", bossId, aliceId);
        create("Carol", aliceId, bossId);
    }

    @Test
    public void shouldFilterByOneToManySelfReference() {
        populate();

        Queried<EmployeeRecord> result = employeeRepository.getPaginatedByOperations(null, null,
                new FilterOperation("reports.name", "EQ", "Carol"));

        assertEquals(Set.of("Alice"), names(result), "Only Carol's manager should be returned");
    }

    @Test
    public void shouldFilterByManyToOneSelfReference() {
        populate();

        Queried<EmployeeRecord> result = employeeRepository.getPaginatedByOperations(null, null,
                new FilterOperation("manager.name", "EQ", "Boss"));

        assertEquals(Set.of("Alice", "Bob"), names(result), "Only Boss's reports should be returned");
    }

    @Test
    public void shouldReturnNullValuesForTopLevelNin() {
        populate();

        Queried<EmployeeRecord> result = employeeRepository.getPaginatedByOperations(null, null,
                new FilterOperation("managerId", "NIN", "[" + bossId + "]"));

        assertEquals(Set.of("Boss", "Carol"), names(result), "Rows without manager should be returned by NIN");
    }

    @Test
    public void shouldRejectAmbiguousRelation() {
        populate();

        assertThrows(IllegalStateException.class, () -> employeeRepository.getPaginatedByOperations(null, null,
                new FilterOperation("ambiguous.name", "EQ", "Carol")));
    }

    private UUID create(String name, UUID managerId, UUID mentorId) {
        EmployeeRecord employee = new EmployeeRecord();
        employee.setName(name);
        employee.setManagerId(managerId);
        employee.setMentorId(mentorId);
        employeeRepository.create(employee);
        return employee.getId();
    }

    private static Set<String> names(Queried<EmployeeRecord> result) {
        return result.stream().map(EmployeeRecord::getName).collect(Collectors.toSet());
    }
}
