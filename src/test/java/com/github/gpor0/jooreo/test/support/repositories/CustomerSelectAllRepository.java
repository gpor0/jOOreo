package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import jakarta.enterprise.context.ApplicationScoped;
import org.jooq.SelectWhereStep;

import static com.github.gpor0.jooreo.dao.records.Tables.CUSTOMER;

/**
 * Repository with custom select without explicit field list.
 */
@ApplicationScoped
public class CustomerSelectAllRepository extends JooreoDao<CustomerRecord> {

    @Override
    public SelectWhereStep<? extends org.jooq.Record> customSelect() {
        return dsl.select().from(CUSTOMER);
    }
}
