package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.ReservationRecord;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;

/**
 * Repository with allow-list and strict limits.
 */
@ApplicationScoped
public class RestrictedReservationRepository extends JooreoDao<ReservationRecord> {

    @Override
    protected Set<String> filterableFields() {
        return Set.of("code", "customerId", "customer.firstName");
    }

    @Override
    protected Set<String> sortableFields() {
        return Set.of("code");
    }

    @Override
    protected int maxPageSize() {
        return 10;
    }

    @Override
    protected int maxOperations() {
        return 3;
    }

    @Override
    protected int maxListItems() {
        return 2;
    }

    @Override
    protected int maxWildcards() {
        return 2;
    }
}
