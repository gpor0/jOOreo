package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.test.support.JooreoTest;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import com.github.gpor0.jooreo.test.support.repositories.CustomerRepository;
import org.jboss.weld.junit5.EnableWeld;
import org.junit.jupiter.api.Test;

import com.github.gpor0.jooreo.operations.FilterOperation;
import jakarta.inject.Inject;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Author: gpor0
 */
@EnableWeld
public class SingleEntityTest extends JooreoTest {

    @Inject
    CustomerRepository customerRepository;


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

    private void createCustomers(String... firstNames) {
        for (String firstName : firstNames) {
            CustomerRecord customer = new CustomerRecord();
            customer.setFirstName(firstName);
            customer.setLastName("May");
            customerRepository.create(customer);
        }
    }

}
