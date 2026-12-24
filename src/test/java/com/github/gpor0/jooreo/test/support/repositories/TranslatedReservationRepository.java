package com.github.gpor0.jooreo.test.support.repositories;

import com.github.gpor0.jooreo.I18nUtil;
import com.github.gpor0.jooreo.dao.JooreoDao;
import com.github.gpor0.jooreo.test.support.records.ReservationRecord;
import jakarta.enterprise.context.ApplicationScoped;
import org.jooq.Table;

import static com.github.gpor0.jooreo.dao.records.Tables.RESERVATION;
import static com.github.gpor0.jooreo.dao.records.Tables.RESERVATION_I18N;

/**
 * Repository reading from derived table with translations.
 */
@ApplicationScoped
public class TranslatedReservationRepository extends JooreoDao<ReservationRecord> {

    @Override
    public Table<? extends org.jooq.Record> table() {
        return I18nUtil.buildSelectFields("en", RESERVATION, RESERVATION_I18N);
    }
}
