package com.github.gpor0.jooreo.test.support.records;

import com.github.gpor0.jooreo.dao.record.JooreoRecord;
import com.github.gpor0.jooreo.dao.records.tables.records.BaseReservationFlightRecord;

/**
 * Record of a table with soft delete column, but without ShallowDeleteFilter.
 */
public class ReservationFlightNoDeleteFilterRecord extends BaseReservationFlightRecord implements JooreoRecord {

}
