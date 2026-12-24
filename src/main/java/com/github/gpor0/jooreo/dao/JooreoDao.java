package com.github.gpor0.jooreo.dao;

import com.github.gpor0.jooreo.*;
import com.github.gpor0.jooreo.annotations.OnDeleteFilter;
import com.github.gpor0.jooreo.annotations.OnInsertFilter;
import com.github.gpor0.jooreo.annotations.OnUpdateFilter;
import com.github.gpor0.jooreo.dao.record.JooreoRecord;
import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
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
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Author: gpor0
 */
public abstract class JooreoDao<R extends TableRecord> {

    private static final Pattern WILDCARDS = Pattern.compile("[*%]+");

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

    /**
     * Override to query a custom select instead of table(). Select should contain primary key of the table, otherwise
     * order of rows (and pagination) is not deterministic unless caller sorts by unique field.
     */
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

    /**
     * Fields that may be used in filters passed as operations to getPaginatedByOperations. Child fields are listed with
     * relation name, e.g. Set.of("firstName", "flights.seat"). All other fields are rejected with
     * {@link UnsupportedParameterException}.
     * <p>
     * All fields are allowed by default (null). Override when operations come from API clients, otherwise clients are able
     * to guess values of columns that are never returned. Server side conditions passed as additionalOperations are not
     * restricted.
     *
     * @return allowed fields or null to allow all fields
     */
    protected Set<String> filterableFields() {
        return null;
    }

    /**
     * Fields that may be used for sorting, same rules as for {@link #filterableFields()} apply.
     *
     * @return allowed fields or null to allow all fields, same as filterable fields by default
     */
    protected Set<String> sortableFields() {
        return filterableFields();
    }

    /**
     * @return maximum accepted limit in getPaginatedByOperations, larger limits are rejected
     */
    protected int maxPageSize() {
        return 1000;
    }

    /**
     * @return maximum number of filters and sort fields in operations, additionalOperations are not limited
     */
    protected int maxOperations() {
        return 50;
    }

    /**
     * @return maximum number of items in text list value ([a,b,c]) in operations, additionalOperations are not limited
     */
    protected int maxListItems() {
        return 1000;
    }

    /**
     * @return maximum number of wildcards in LIKE and LIKEIC value in operations, additionalOperations are not limited
     */
    protected int maxWildcards() {
        return 5;
    }

    /**
     * Returns all rows without limit. Use getPaginatedByOperations for tables that may grow large.
     */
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

    /**
     * @param offset               first row, 0 by default
     * @param limit                page size, 20 by default, see {@link #maxPageSize()}
     * @param operations           filters and sorting requested by the client, restricted by {@link #filterableFields()},
     *                             {@link #sortableFields()} and limits
     * @param additionalOperations trusted operations added by the server, not restricted
     */
    public Queried<R> getPaginatedByOperations(Integer offset, Integer limit, DataOperation[] operations, DataOperation... additionalOperations) {

        if (offset != null && offset < 0) {
            throw new ParameterSyntaxException("offset", offset);
        }
        if (limit != null && (limit < 0 || limit > maxPageSize())) {
            throw new ParameterSyntaxException("limit", limit);
        }
        validateOperations(operations);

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
        addPrimaryKeyOrder(table, customSelect, orderBy);

        selectStep.where(conditions);

        // count is calculated on the same select (including custom select) as returned rows
        long count = dsl.fetchCount(selectStep);

        if (!orderBy.isEmpty()) {
            selectStep.orderBy(orderBy);
        }

        final Stream<R> ts = selectStep
                .limit(offset == null ? 0 : offset, limit == null ? Math.min(20, maxPageSize()) : limit).fetch(toRecord())
                .stream();

        return Queried.result(count, ts);
    }

    /**
     * Rejects client operations on fields that are not allowed and operations that are too expensive.
     */
    private void validateOperations(DataOperation[] operations) {
        if (operations == null) {
            return;
        }
        if (operations.length > maxOperations()) {
            throw new ParameterSyntaxException("filter", "more than " + maxOperations() + " operations");
        }

        final Set<String> filterable = normalize(filterableFields());
        final Set<String> sortable = normalize(sortableFields());

        for (DataOperation operation : operations) {
            if (operation instanceof FilterOperation) {
                final FilterOperation filter = (FilterOperation) operation;
                checkAllowed(filterable, filter.getField());
                checkValueSize(filter);
            } else if (operation instanceof OrderByOperation) {
                checkAllowed(sortable, ((OrderByOperation) operation).getField());
            }
        }
    }

    private static Set<String> normalize(Set<String> fields) {
        return fields == null ? null : fields.stream().map(Jooreo::camelToSnake).collect(Collectors.toSet());
    }

    private static void checkAllowed(Set<String> allowed, String field) {
        // missing field name is rejected later as syntax error
        if (allowed != null && field != null && !allowed.contains(Jooreo.camelToSnake(field))) {
            throw new UnsupportedParameterException(field);
        }
    }

    private void checkValueSize(FilterOperation filter) {
        if (filter.getOperation() == null || !(filter.getValue() instanceof String)) {
            return;
        }
        final String value = (String) filter.getValue();
        switch (filter.getOperation().toUpperCase(Locale.ROOT)) {
            case "IN":
            case "NIN":
            case "INIC":
            case "NINIC":
                if (value.chars().filter(c -> c == ',').count() >= maxListItems()) {
                    throw new ParameterSyntaxException(filter.getField(), "more than " + maxListItems() + " items");
                }
                break;
            case "LIKE":
            case "LIKEIC":
                if (WILDCARDS.matcher(value).results().count() > maxWildcards()) {
                    throw new ParameterSyntaxException(filter.getField(), "more than " + maxWildcards() + " wildcards");
                }
                break;
            default:
        }
    }

    /**
     * Appends primary key fields to order by clause, so pagination is deterministic. Key of the record table is used for
     * derived tables, which have no key metadata. Custom select is ordered only by key fields it contains.
     */
    private void addPrimaryKeyOrder(Table<?> table, Select<?> customSelect, List<SortField<?>> orderBy) {
        UniqueKey<?> primaryKey = table.getPrimaryKey() != null ? table.getPrimaryKey() : this.table.getPrimaryKey();
        if (primaryKey == null) {
            return;
        }
        for (TableField<?, ?> pkField : primaryKey.getFields()) {
            boolean alreadyOrdered = orderBy.stream().anyMatch(sortField -> sortField.getName().equalsIgnoreCase(pkField.getName()));
            if (!alreadyOrdered) {
                findKeyField(table, customSelect, pkField).ifPresent(field -> orderBy.add(field.asc()));
            }
        }
    }

    private static Optional<Field<?>> findKeyField(Table<?> table, Select<?> customSelect, TableField<?, ?> pkField) {
        if (customSelect == null) {
            return table.fieldStream().filter(field -> field.getName().equalsIgnoreCase(pkField.getName())).findFirst();
        }
        final List<Field<?>> selected = selectedFields(customSelect)
                .filter(field -> field.getName().equalsIgnoreCase(pkField.getName())).collect(Collectors.toList());
        // joined tables may have key column with the same name
        return selected.stream().filter(pkField::equals).findFirst()
                .or(() -> selected.size() == 1 ? Optional.of(selected.get(0)) : Optional.empty());
    }

    private static Stream<Field<?>> selectedFields(Select<?> select) {
        final List<Field<?>> fields = new ArrayList<>();
        select.$select().forEach(selected -> {
            if (selected instanceof Field) {
                fields.add((Field<?>) selected);
            }
        });
        // select without explicit fields returns all fields of its tables
        return select.$select().isEmpty() ? select.$from().stream().flatMap(from -> from.fieldStream()) : fields.stream();
    }

    protected List<Condition> getFilterFields(DataOperation... operations) {

        // ignoring unknown operation could return rows that caller wanted to filter out
        Stream.of(operations)
                .filter(operation -> operation != null && !(operation instanceof FilterOperation) && !(operation instanceof OrderByOperation))
                .findFirst().ifPresent(operation -> {
                    throw new IllegalArgumentException("Unsupported operation " + operation.getClass().getName());
                });

        return Stream.of(operations)
                .filter(operation -> operation instanceof FilterOperation)
                .filter(op -> {
                    String fieldName = ((FilterOperation) op).getField();
                    return fieldName == null || !fieldName.contains(".");
                })
                .map(op -> Jooreo.buildCondition(table(), op)).collect(Collectors.toList());
    }

    protected List<SortField<?>> getSortFields(DataOperation... operations) {
        return Stream.of(operations)
                .filter(operation -> operation instanceof OrderByOperation)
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
