package com.github.gpor0.jooreo.dao;

import com.github.gpor0.jooreo.*;
import com.github.gpor0.jooreo.annotations.OnDeleteFilter;
import com.github.gpor0.jooreo.annotations.OnInsertFilter;
import com.github.gpor0.jooreo.annotations.OnUpdateFilter;
import com.github.gpor0.jooreo.dao.record.JooreoRecord;
import com.github.gpor0.jooreo.exceptions.UnsupportedParameterException;
import com.github.gpor0.jooreo.filters.defaults.OnDeleteDefaultFilter;
import com.github.gpor0.jooreo.filters.defaults.OnInsertDefaultFilter;
import com.github.gpor0.jooreo.filters.defaults.OnUpdateDefaultFilter;
import com.github.gpor0.jooreo.operations.DataOperation;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import org.jooq.*;
import org.jooq.impl.DSL;


import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Author: gpor0
 */
public abstract class JooreoDao<R extends TableRecord> {

    @Inject
    protected RequestContextProxy user;

    @Inject
    protected DSLContext dsl;

    protected Class<R> clazz;
    protected JooreoInsertFilter onInsert = new OnInsertDefaultFilter();
    protected JooreoRecordFilter onUpdate = new OnUpdateDefaultFilter();
    protected JooreoRecordFilter onDelete = new OnDeleteDefaultFilter();
    private Table<? extends org.jooq.Record> table;

    private static final JooreoRecordFilter createFilterInstance(Class<?> f) {
        try {
            Constructor<?> constructor = f.getConstructor();
            return (JooreoRecordFilter) constructor.newInstance();
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | InstantiationException e) {
            throw new RuntimeException("Cannot create instance of filter", e);
        }
    }

    private static final JooreoInsertFilter createInsertFilterInstance(Class<?> f) {
        try {
            Constructor<?> constructor = f.getConstructor();
            return (JooreoInsertFilter) constructor.newInstance();
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException | InstantiationException e) {
            throw new RuntimeException("Cannot create instance of filter", e);
        }
    }

    @PostConstruct
    public void init() {
        try {
            if (this.getClass().getGenericSuperclass() instanceof ParameterizedType) {
                this.clazz = (Class<R>) ((ParameterizedType) this.getClass().getGenericSuperclass()).getActualTypeArguments()[0];
            } else {
                this.clazz = (Class<R>) ((ParameterizedType) this.getClass().getSuperclass().getGenericSuperclass()).getActualTypeArguments()[0];
            }
            this.table = clazz.getConstructor().newInstance().getTable();

            Optional.ofNullable(this.clazz.getAnnotation(OnInsertFilter.class)).ifPresent(a -> onInsert = createInsertFilterInstance(a.value()));
            Optional.ofNullable(this.clazz.getAnnotation(OnUpdateFilter.class)).ifPresent(a -> onUpdate = createFilterInstance(a.value()));
            Optional.ofNullable(this.clazz.getAnnotation(OnDeleteFilter.class)).ifPresent(a -> onDelete = createFilterInstance(a.value()));
        } catch (Exception e) {
            throw new RuntimeException("Unable to make instance of " + this.getClass(), e);
        }
    }

    public Table<? extends org.jooq.Record> table() {
        return table;
    }

    public SelectWhereStep<? extends org.jooq.Record> customSelect() {
        return null;
    }

    /**
     * Soft deleted rows are never returned by default. Override and return true to let callers of
     * getPaginatedByOperations reach them with an explicit filter on the soft delete column, e.g. deleted:EQ:1 or
     * isDeleted:EQ:true. Queries without such filter still return only rows that are not deleted.
     * <p>
     * Enable with care when filters come directly from API clients, since clients are then able to read deleted rows.
     *
     * @return true if explicit filter on soft delete column replaces the default soft delete condition
     */
    protected boolean allowDeletedFilter() {
        return false;
    }

    public Queried<R> getAll() {
        SelectWhereStep<? extends org.jooq.Record> customSelect = customSelect();
        SelectWhereStep<? extends org.jooq.Record> select = customSelect == null ? dsl.selectFrom(table()) : customSelect;

        Jooreo.notDeletedCondition(table()).ifPresent(select::where);

        int count = dsl.fetchCount(select);
        Stream<R> ts = select.fetch(toRecord()).stream();

        return Queried.result(Long.valueOf(count), ts);
    }

    public Queried<R> getPaginatedByOperations(Integer offset, Integer limit, DataOperation... operations) {
        return getPaginatedByOperations(offset, limit, operations, null);
    }

    public Queried<R> getPaginatedByOperations(Integer offset, Integer limit, DataOperation[] operations, DataOperation... additionalOperations) {

        final Table<? extends org.jooq.Record> table = table();
        final SelectWhereStep<? extends org.jooq.Record> customSelect = customSelect();
        final SelectWhereStep<? extends org.jooq.Record> selectStep = customSelect == null ? dsl.selectFrom(table) : customSelect;

        DataOperation[] ops = operations == null ? new DataOperation[]{} : operations;

        if (additionalOperations != null && additionalOperations.length > 0) {
            ops = Arrays.copyOf(ops, ops.length + additionalOperations.length);
            for (int i = 0; i < additionalOperations.length; i++) {
                ops[ops.length - additionalOperations.length + i] = additionalOperations[i];
            }
        }

        final List<Condition> conditions = new ArrayList<>(getFilterFields(ops));
        if (!allowDeletedFilter() || !Jooreo.hasDeletedFilter(table, ops)) {
            Jooreo.notDeletedCondition(table).ifPresent(conditions::add);
        }
        conditions.addAll(Jooreo.getExistConditions(clazz, dsl, table, ops));

        final List<SortField<?>> orderBy = new ArrayList<>(getSortFields(ops));
        if (customSelect == null) {
            addPrimaryKeyOrder(table, orderBy);
        }

        selectStep.where(conditions);

        // count is calculated on the same select (including custom select) as returned rows
        long count = dsl.fetchCount(selectStep);

        if (!orderBy.isEmpty()) {
            selectStep.orderBy(orderBy);
        }

        final Stream<R> ts = selectStep
                .limit(offset == null ? 0 : offset, limit == null ? 20 : limit).fetch(toRecord())
                .stream();

        return Queried.result(count, ts);
    }

    /**
     * Appends primary key fields to order by clause, so pagination is deterministic.
     */
    private static void addPrimaryKeyOrder(Table<?> table, List<SortField<?>> orderBy) {
        UniqueKey<?> primaryKey = table.getPrimaryKey();
        if (primaryKey == null) {
            return;
        }
        for (TableField<?, ?> pkField : primaryKey.getFields()) {
            boolean alreadyOrdered = orderBy.stream().anyMatch(sortField -> sortField.getName().equalsIgnoreCase(pkField.getName()));
            if (!alreadyOrdered) {
                orderBy.add(pkField.asc());
            }
        }
    }

    protected List<Condition> getFilterFields(DataOperation... operations) {

        return Stream.of(operations)
                .filter(operation -> operation != null && operation.getClass() == FilterOperation.class)
                .filter(op -> {
                    String fieldName = ((FilterOperation) op).getField();
                    return fieldName == null || !fieldName.contains(".");
                })
                .map(op -> Jooreo.buildCondition(table(), op)).collect(Collectors.toList());
    }

    protected List<SortField<?>> getSortFields(DataOperation... operations) {
        return Stream.of(operations)
                .filter(operation -> operation != null && operation.getClass() == OrderByOperation.class)
                .map(op -> {
                    final OrderByOperation orderOp = (OrderByOperation) op;
                    final String fieldName = Jooreo.camelToSnake(orderOp.getField());
                    Field<?> field =
                            table().fieldStream().filter(column -> column.getName().equalsIgnoreCase(fieldName)).findFirst()
                                    .orElseThrow(() -> new UnsupportedParameterException(orderOp.getField(), orderOp.isAsc() ? "asc" : "desc"));
                    return orderOp.isAsc() ? field.asc() : field.desc();
                }).collect(Collectors.toList());
    }

    public int create(R r) {
        if (r instanceof JooreoRecord) {
            ((JooreoRecord) r).dsl(dsl);
        }
        return onInsert.filter(dsl, r);
    }

    public R update(R r) {
        return onUpdate.filter(dsl, r);
    }

    public R delete(R r) {
        return onDelete.filter(dsl, r);
    }

    public RecordMapper<org.jooq.Record, R> toRecord() {
        return Jooreo.to(clazz, dsl);
    }
}
