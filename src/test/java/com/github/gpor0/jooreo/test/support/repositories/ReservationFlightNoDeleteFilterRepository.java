package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.ReservationFlightNoDeleteFilterRecord;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * Repository of records without ShallowDeleteFilter, explicit filter on soft deleted rows is not allowed.
 */
@ApplicationScoped
public class ReservationFlightNoDeleteFilterRepository extends JooreoDao<ReservationFlightNoDeleteFilterRecord> {

}
