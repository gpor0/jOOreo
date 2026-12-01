package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.test.support.JooreoTest;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import com.github.gpor0.jooreo.test.support.repositories.CustomerRepository;
import org.jboss.weld.junit5.EnableWeld;
import org.junit.jupiter.api.Test;

import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;
import com.github.gpor0.jooreo.test.support.records.ReservationRecord;
import com.github.gpor0.jooreo.test.support.repositories.CustomerWithReservationRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationRepository;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Author: gpor0
 */
@EnableWeld
public class SingleEntityTest extends JooreoTest {

    @Inject
    CustomerRepository customerRepository;

    @Inject
    ReservationRepository reservationRepository;

    @Inject
    CustomerWithReservationRepository customerWithReservationRepository;


    @Test
    public void shouldReturnTotalCount() {
        CustomerRecord customer = new CustomerRecord();
        customer.setFirstName("Ashley");
        customer.setLastName("Sinclair");
        customerRepository.create(customer);

        CustomerRecord customer2 = new CustomerRecord();
        customer2.setFirstName("Marsha");
        customer2.setLastName("May");
        customerRepository.create(customer2);

        Queried<CustomerRecord> all = customerRepository.getAll();
        assert all.getTotalCount() == 2;
    }

    @Test
    public void shouldUpdateField() {
        CustomerRecord customer = new CustomerRecord();
        customer.setFirstName("Lauren");
        customer.setLastName("May");
        customerRepository.create(customer);

        Queried<CustomerRecord> all = customerRepository.getAll();
        assert all.getTotalCount() == 1;

        CustomerRecord createdCustomer = customerRepository.getById(customer.getId());
        createdCustomer.setFirstName("Lauryn");
        customerRepository.update(createdCustomer);

        CustomerRecord updatedCustomer = customerRepository.getById(customer.getId());

        assert "Lauryn".equals(updatedCustomer.getFirstName());
    }

    @Test
    public void shouldFilterByInIgnoreCase() {
        createCustomers("Ashley", "Marsha", "Lauren");

        Queried<CustomerRecord> result = customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "INIC", "[ASHLEY,marsha]"));

        assertEquals(2L, result.getTotalCount(), "Total count of INIC filtered result should match");
        assertEquals(Set.of("Ashley", "Marsha"), result.stream().map(CustomerRecord::getFirstName).collect(Collectors.toSet()));
    }

    @Test
    public void shouldFilterByNotInIgnoreCase() {
        createCustomers("Ashley", "Marsha", "Lauren");

        Queried<CustomerRecord> result = customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "NINIC", "[ASHLEY,marsha]"));

        assertEquals(1L, result.getTotalCount(), "Total count of NINIC filtered result should match");
        assertEquals(Set.of("Lauren"), result.stream().map(CustomerRecord::getFirstName).collect(Collectors.toSet()));
    }

    @Test
    public void shouldRejectMissingValue() {
        createCustomers("Ashley");

        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "LIKE", null)));
        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "INIC", null)));
        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "GT", null)));
    }

    @Test
    public void shouldRejectInvalidValue() {
        createCustomers("Ashley");

        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("id", "EQ", "not-a-uuid")));
        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("id", "IN", "[not-a-uuid]")));
        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("dc", "GT", "yesterday")));
        assertThrows(ParameterSyntaxException.class, () -> customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "IN", "Ashley")));
    }

    @Test
    public void shouldHandleEmptyList() {
        createCustomers("Ashley", "Marsha");

        assertEquals(0L, customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("id", "IN", "[]")).getTotalCount());
        assertEquals(2L, customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("id", "NIN", "[]")).getTotalCount());
    }

    @Test
    public void shouldFilterByEpochMillis() {
        createCustomers("Ashley");

        assertEquals(1L, customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("dc", "GT", "0")).getTotalCount());
    }

    @Test
    public void shouldFilterByValueWithColon() {
        createCustomers("12:30", "Marsha");

        Queried<CustomerRecord> result = customerRepository.getPaginatedByOperations(null, null, FilterOperation.parse("firstName:EQ:12:30"));

        assertEquals(1L, result.getTotalCount());
    }

    @Test
    public void shouldOrderByCamelCaseField() {
        createCustomers("Ashley", "Marsha", "Lauren");

        Queried<CustomerRecord> result = customerRepository.getPaginatedByOperations(null, null, new OrderByOperation("firstName", false));

        assertEquals(List.of("Marsha", "Lauren", "Ashley"), result.stream().map(CustomerRecord::getFirstName).collect(Collectors.toList()));
    }

    @Test
    public void shouldCountCustomSelect() {
        createCustomers("Ashley", "Marsha");
        CustomerRecord customer = customerRepository.getPaginatedByOperations(null, null,
                new FilterOperation("firstName", "EQ", "Ashley")).stream().findFirst().orElseThrow();

        ReservationRecord reservation = new ReservationRecord();
        reservation.setCustomerId(customer.getId());
        reservation.setCode("R1");
        reservationRepository.create(reservation);

        Queried<CustomerRecord> result = customerWithReservationRepository.getPaginatedByOperations(null, null);

        assertEquals(1L, result.getTotalCount(), "Count should be calculated on custom select");
        assertEquals(1, result.stream().count());
        assertEquals(1L, customerWithReservationRepository.getAll().getTotalCount());
    }

    @Test
    public void shouldKeepProvidedId() {
        UUID id = UUIDv7.randomUUID();
        CustomerRecord customer = new CustomerRecord();
        customer.setId(id);
        customer.setFirstName("Ashley");
        customer.setLastName("May");
        customerRepository.create(customer);

        assertEquals(id, customer.getId());
        assertNotNull(customerRepository.getById(id));
    }

    private void createCustomers(String... firstNames) {
        for (String firstName : firstNames) {
            CustomerRecord customer = new CustomerRecord();
            customer.setFirstName(firstName);
            customer.setLastName("May");
            customerRepository.create(customer);
        }
    }

}
