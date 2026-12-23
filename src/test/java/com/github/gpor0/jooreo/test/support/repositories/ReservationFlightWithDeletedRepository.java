package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.ReservationFlightRecord;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Repository allowing explicit filter on soft deleted rows.
 */
@ApplicationScoped
public class ReservationFlightWithDeletedRepository extends JooreoDao<ReservationFlightRecord> {

    @Override
    protected boolean allowDeletedFilter() {
        return true;
    }
}
