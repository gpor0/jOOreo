package com.github.gpor0.jooreo.test.support.records;

import com.github.gpor0.jooreo.annotations.ManyToOne;
import com.github.gpor0.jooreo.annotations.OnInsertFilter;
import com.github.gpor0.jooreo.annotations.OneToMany;
import com.github.gpor0.jooreo.dao.record.JooreoRecord;
import com.github.gpor0.jooreo.dao.records.tables.records.BaseEmployeeRecord;
import com.github.gpor0.jooreo.filters.AuditCreateFilter;

import java.util.List;

/**
 * Self referencing record with two foreign keys to the same table (manager_id, mentor_id).
 */
@OnInsertFilter(AuditCreateFilter.class)
public class EmployeeRecord extends BaseEmployeeRecord implements JooreoRecord {

    @ManyToOne(field = "manager_id")
    private EmployeeRecord manager;

    @OneToMany(childField = "manager_id")
    private List<EmployeeRecord> reports;

    // foreign key column is not specified - ambiguous between manager_id and mentor_id
    @OneToMany
    private List<EmployeeRecord> ambiguous;
}
