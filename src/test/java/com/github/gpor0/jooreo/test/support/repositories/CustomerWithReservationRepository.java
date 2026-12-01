package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import jakarta.enterprise.context.ApplicationScoped;
import org.jooq.SelectWhereStep;

import static com.github.gpor0.jooreo.dao.records.Tables.CUSTOMER;
import static com.github.gpor0.jooreo.dao.records.Tables.RESERVATION;

/**
 * Repository with custom select returning only customers with a reservation.
 */
@ApplicationScoped
public class CustomerWithReservationRepository extends JooreoDao<CustomerRecord> {

    @Override
    public SelectWhereStep<? extends org.jooq.Record> customSelect() {
        return dsl.selectDistinct(CUSTOMER.fields()).from(CUSTOMER).join(RESERVATION).on(RESERVATION.CUSTOMER_ID.eq(CUSTOMER.ID));
    }
}
