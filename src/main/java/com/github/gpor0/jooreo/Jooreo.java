package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.annotations.ManyToOne;
import com.github.gpor0.jooreo.annotations.OneToMany;
import com.github.gpor0.jooreo.dao.record.JooreoRecord;
import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
import com.github.gpor0.jooreo.exceptions.UnsupportedParameterException;
import com.github.gpor0.jooreo.operations.DataOperation;
import com.github.gpor0.jooreo.operations.FilterOperation;
import org.jooq.Record;
import org.jooq.*;
import org.jooq.impl.DSL;
import org.jooq.types.UByte;
import org.jooq.types.UInteger;
import org.jooq.types.ULong;
import org.jooq.types.UShort;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Author: gpor0
 */
public class Jooreo {

    private static final Map<Class, Table> CLASS_TABLE_MAP = new ConcurrentHashMap<>();

    /**
     * Negative child filters are executed as NOT EXISTS with the matching positive operation.
     */
    private static final Map<String, String> NEGATED_CHILD_OPERATIONS = Map.of(
            "NIN", "IN",
            "NINIC", "INIC",
            "NEQ", "EQ",
            "NEQIC", "EQIC");

    private static final String CHILD_ALIAS = "jooreo_child";

    private static final Pattern EPOCH_MILLIS = Pattern.compile("-?\\d+");

    /**
     * Operations working on text representation of the column, value is not converted to numeric or boolean column type.
     */
    private static final Set<String> TEXT_OPERATIONS = Set.of("LIKE", "LIKEIC", "EQIC", "NEQIC");

    private static final int MAX_NUMBER_LENGTH = 400;

    private static final int MAX_NUMBER_SCALE = 1000;

    private static boolean isNumberOrBoolean(Class<?> type) {
        return Number.class.isAssignableFrom(type) || type == Boolean.class;
    }

    private static Boolean convertBoolean(String value) {
        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "true":
            case "1":
            case "t":
            case "y":
            case "yes":
            case "on":
                return true;
            case "false":
            case "0":
            case "f":
            case "n":
            case "no":
            case "off":
                return false;
            default:
                throw new IllegalArgumentException("Invalid boolean");
        }
    }

    /**
     * Strict number conversion. Size is limited, since expanding values like 1e999999999 is very expensive.
     */
    private static Object convertNumber(DataType<?> dataType, String rawValue) {
        final Class<?> type = dataType.getType();
        String value = rawValue.trim();
        if (dataType.isInteger() && ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value))) {
            value = "true".equalsIgnoreCase(value) ? "1" : "0";
        }
        if (value.length() > MAX_NUMBER_LENGTH) {
            throw new NumberFormatException("Number is too long");
        }
        final BigDecimal number = new BigDecimal(value);
        if (number.scale() > MAX_NUMBER_SCALE || number.scale() < -MAX_NUMBER_SCALE) {
            throw new NumberFormatException("Number is out of range");
        }
        if (type == Integer.class) {
            return number.intValueExact();
        } else if (type == Long.class) {
            return number.longValueExact();
        } else if (type == Short.class) {
            return number.shortValueExact();
        } else if (type == Byte.class) {
            return number.byteValueExact();
        } else if (type == BigInteger.class) {
            return number.toBigIntegerExact();
        } else if (type == BigDecimal.class) {
            return number;
        } else if (type == Double.class) {
            return number.doubleValue();
        } else if (type == Float.class) {
            return number.floatValue();
        }
        final String plain = number.toPlainString();
        if (type == UByte.class) {
            return UByte.valueOf(plain);
        } else if (type == UShort.class) {
            return UShort.valueOf(plain);
        } else if (type == UInteger.class) {
            return UInteger.valueOf(plain);
        } else if (type == ULong.class) {
            return ULong.valueOf(plain);
        }
        // custom number type, converted by jOOQ
        return plain;
    }

    static Object convertToFieldType(DataType dataType, String value) {
        final Class<?> type = dataType.getType();
        if (dataType.isDateTime() || isTemporalType(type)) {
            return convertTemporal(type, value.trim());
        } else if (type == UUID.class) {
            return UUID.fromString(value.trim());
        } else if (type == Boolean.class) {
            return convertBoolean(value);
        } else if (Number.class.isAssignableFrom(type)) {
            return convertNumber(dataType, value);
        } else if (dataType.isInteger() && ("false".equals(value) || "true".equals(value))) {
            return Boolean.valueOf(value) ? 1 : 0;
        }
        //todo support converters

        return value;
    }

    private static boolean isTemporalType(Class<?> type) {
        return type == OffsetDateTime.class || type == OffsetTime.class || type == Instant.class
                || type == LocalDate.class || type == LocalDateTime.class || type == LocalTime.class;
    }

    /**
     * Supported formats:
     * <ul>
     *     <li>epoch millis, e.g. 1704067200000</li>
     *     <li>ISO date time with offset or zone, e.g. 2024-01-01T10:15:30Z, 2024-01-01T10:15:30+01:00</li>
     *     <li>ISO local date time, e.g. 2024-01-01T10:15:30</li>
     *     <li>ISO local date (yyyy-MM-dd), e.g. 2024-01-01 - interpreted as start of day</li>
     * </ul>
     * Values without zone information are interpreted in the JVM default time zone.
     */
    private static Object convertTemporal(Class<?> type, String value) {
        if (EPOCH_MILLIS.matcher(value).matches()) {
            return convertInstant(type, Instant.ofEpochMilli(Long.parseLong(value)));
        }
        if (value.indexOf('T') < 0) {
            return convertLocal(type, LocalDate.parse(value).atStartOfDay());
        }
        try {
            return convertZoned(type, ZonedDateTime.parse(value));
        } catch (DateTimeParseException e) {
            return convertLocal(type, LocalDateTime.parse(value));
        }
    }

    private static Object convertZoned(Class<?> type, ZonedDateTime dateTime) {
        if (type == OffsetDateTime.class) {
            return dateTime.toOffsetDateTime();
        } else if (type == OffsetTime.class) {
            return dateTime.toOffsetDateTime().toOffsetTime();
        } else if (type == ZonedDateTime.class) {
            return dateTime;
        }
        return convertInstant(type, dateTime.toInstant());
    }

    private static Object convertLocal(Class<?> type, LocalDateTime dateTime) {
        if (type == LocalDateTime.class) {
            return dateTime;
        } else if (type == LocalDate.class) {
            return dateTime.toLocalDate();
        } else if (type == LocalTime.class) {
            return dateTime.toLocalTime();
        } else if (type == Timestamp.class) {
            return Timestamp.valueOf(dateTime);
        } else if (type == java.sql.Date.class) {
            return java.sql.Date.valueOf(dateTime.toLocalDate());
        } else if (type == java.sql.Time.class) {
            return java.sql.Time.valueOf(dateTime.toLocalTime());
        }
        return convertInstant(type, dateTime.atZone(ZoneId.systemDefault()).toInstant());
    }

    /**
     * Converts instant to the given date/time type. Types without zone information use the JVM default time zone,
     * zoned types use UTC.
     *
     * @throws IllegalArgumentException if type is not a supported date/time type
     */
    public static Object convertInstant(Class<?> type, Instant instant) {
        if (type == Instant.class) {
            return instant;
        } else if (type == OffsetDateTime.class) {
            return instant.atOffset(ZoneOffset.UTC);
        } else if (type == OffsetTime.class) {
            return instant.atOffset(ZoneOffset.UTC).toOffsetTime();
        } else if (type == ZonedDateTime.class) {
            return instant.atZone(ZoneOffset.UTC);
        }
        final LocalDateTime local = LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
        if (type == LocalDateTime.class || type == LocalDate.class || type == LocalTime.class
                || type == java.sql.Date.class || type == java.sql.Time.class) {
            return convertLocal(type, local);
        } else if (type == Timestamp.class) {
            return Timestamp.from(instant);
        } else if (type == java.util.Date.class) {
            return java.util.Date.from(instant);
        } else if (type == Long.class || type == long.class) {
            return instant.toEpochMilli();
        }
        throw new IllegalArgumentException("Unsupported date/time type " + type.getName());
    }

    private static Object convertValue(Field<?> field, String fieldName, String value) {
        try {
            return convertToFieldType(field.getDataType(), value);
        } catch (RuntimeException e) {
            throw new ParameterSyntaxException(fieldName, value);
        }
    }

    /**
     * Parses list value in format [a,b,c]. Items are trimmed, [] is an empty list.
     */
    private static List<Object> listValue(Field<?> field, String fieldName, Object rawValue, boolean ignoreCase) {
        final List<?> items;
        if (rawValue instanceof Collection) {
            items = new ArrayList<>((Collection<?>) rawValue);
        } else if (rawValue instanceof String) {
            final String strValue = ((String) rawValue).trim();
            if (!strValue.startsWith("[") || !strValue.endsWith("]")) {
                throw new ParameterSyntaxException(fieldName, rawValue);
            }
            final String inner = strValue.substring(1, strValue.length() - 1).trim();
            items = inner.isEmpty() ? Collections.emptyList() : Stream.of(inner.split(",", -1)).map(String::trim).collect(Collectors.toList());
        } else {
            throw new ParameterSyntaxException(fieldName, rawValue);
        }

        return items.stream().map(item -> {
            if (ignoreCase) {
                return item == null ? null : item.toString().toLowerCase(Locale.ROOT);
            }
            return item instanceof String ? convertValue(field, fieldName, (String) item) : item;
        }).collect(Collectors.toList());
    }

    private static Field<String> lowerCase(Field<?> field) {
        return DSL.lower(field.getType() == String.class ? (Field<String>) field : field.cast(String.class));
    }

    /**
     * Negative filters also match rows where the value is not set.
     */
    private static Condition orNull(Field<?> field, Condition condition) {
        return condition.or(field.isNull());
    }

    private static Optional<Field<?>> findField(Table<?> table, String name) {
        return table.fieldStream().filter(column -> column.getName().equalsIgnoreCase(name)).findFirst();
    }

    public static final <R extends TableRecord> Condition buildCondition(Table<? extends org.jooq.Record> table, DataOperation op) {
        final FilterOperation filter = (FilterOperation) op;
        String fieldNameStr = filter.getField();

        if (fieldNameStr == null || fieldNameStr.isBlank()) {
            throw new ParameterSyntaxException("filter", filter.getValue());
        }

        if (fieldNameStr.contains(".")) {
            String[] split = fieldNameStr.split("\\.");
            fieldNameStr = split[split.length - 1];
        }

        final String fieldName = camelToSnake(fieldNameStr);
        final Field field = findField(table, fieldName).orElseThrow(() -> new UnsupportedParameterException(fieldName));
        final Object rawValue = filter.getValue();

        if (filter.getOperation() == null) {
            throw new ParameterSyntaxException(fieldName, rawValue);
        }
        final String operation = filter.getOperation().toUpperCase(Locale.ROOT);

        switch (operation) {
            case "ISNULL":
                return field.isNull();
            case "ISNOTNULL":
                return field.isNotNull();
            case "IN":
                return field.in(listValue(field, fieldName, rawValue, false));
            case "NIN":
                return orNull(field, field.notIn(listValue(field, fieldName, rawValue, false)));
            case "INIC":
                return lowerCase(field).in(listValue(field, fieldName, rawValue, true));
            case "NINIC":
                return orNull(field, lowerCase(field).notIn(listValue(field, fieldName, rawValue, true)));
        }

        final boolean keepText = TEXT_OPERATIONS.contains(operation) && isNumberOrBoolean(field.getType());
        final Object val = rawValue instanceof String && !keepText ? convertValue(field, fieldName, (String) rawValue) : rawValue;

        if (val instanceof String) {
            String strValue = (String) val;
            switch (operation) {
                case "LIKE":
                    return field.like(strValue.replace("*", "%"));
                case "LIKEIC":
                    return field.likeIgnoreCase(strValue.replace("*", "%"));
                case "NEQIC":
                    return orNull(field, field.notEqualIgnoreCase(strValue));
                case "EQIC":
                    return field.equalIgnoreCase(strValue);
            }
        }

        switch (operation) {
            case "EQ":
                return field.equal(val);
            case "NEQ":
                // NEQ null is rendered by jOOQ as IS NOT NULL
                return val == null ? field.notEqual(val) : orNull(field, field.notEqual(val));
        }

        if (val != null) {
            switch (operation) {
                case "GT":
                    return field.greaterThan(val);
                case "GTE":
                    return field.greaterOrEqual(val);
                case "LT":
                    return field.lessThan(val);
                case "LTE":
                    return field.lessOrEqual(val);
            }
        }

        throw new ParameterSyntaxException(fieldName, rawValue);
    }

    /**
     * Soft delete condition for tables with deleted (integer) or is_deleted (boolean) column.
     *
     * @param table table to check
     * @return condition matching rows that are not deleted, empty if table does not support soft delete
     */
    public static Optional<Condition> notDeletedCondition(Table<?> table) {
        Optional<Field<?>> deletedField = findField(table, "deleted");
        if (deletedField.isPresent()) {
            return Optional.of(((Field<Integer>) deletedField.get()).eq(0));
        }
        return findField(table, "is_deleted").map(f -> ((Field<Boolean>) f).eq(false));
    }

    /**
     * Checks if any filter explicitly targets the soft delete column (deleted or is_deleted) of the given table.
     * Child filters (relation.field) are not considered.
     *
     * @param table      table to check
     * @param operations array of parsed operations
     * @return true if soft delete column is filtered explicitly
     */
    public static boolean hasDeletedFilter(Table<?> table, DataOperation... operations) {
        return findField(table, "deleted").or(() -> findField(table, "is_deleted"))
                .map(deletedField -> Stream.of(operations)
                        .filter(FilterOperation.class::isInstance)
                        .map(op -> ((FilterOperation) op).getField())
                        .anyMatch(name -> name != null && !name.contains(".") && deletedField.getName().equalsIgnoreCase(camelToSnake(name))))
                .orElse(false);
    }

    private static Table getTable(Class<?> recordClass, FilterOperation op) {
        Table table = CLASS_TABLE_MAP.get(recordClass);
        if (table != null) {
            return table;
        }
        try {
            final Constructor<?> constructor = recordClass.getConstructor();
            final TableRecord tableRecord = (TableRecord) constructor.newInstance();
            CLASS_TABLE_MAP.putIfAbsent(recordClass, tableRecord.getTable());
            return tableRecord.getTable();
        } catch (NoSuchMethodException | InstantiationException | IllegalAccessException | InvocationTargetException |
                 ClassCastException e) {
            throw new UnsupportedParameterException(op.getField(), op.getValue());
        }
    }

    private static Optional<java.lang.reflect.Field> findRelationField(Class<?> clazz, String name) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getName().equals(name) && (f.getAnnotation(OneToMany.class) != null || f.getAnnotation(ManyToOne.class) != null)) {
                    return Optional.of(f);
                }
            }
        }
        return Optional.empty();
    }

    private static Class<?> relationClass(java.lang.reflect.Field f) {
        Type genericType = f.getGenericType();
        if (genericType instanceof ParameterizedType) {
            return (Class<?>) ((ParameterizedType) genericType).getActualTypeArguments()[0];
        }
        return f.getType();
    }

    /**
     * Builds join condition between parent table and aliased child table. Relation direction is defined by annotation:
     * {@link OneToMany} - child references parent, {@link ManyToOne} - parent references child.
     * Keys are resolved from parentTable, columns from parentInQuery, which may be a derived table without key metadata.
     */
    private static Condition joinCondition(Table<?> parentTable, Table<?> parentInQuery, Table<?> childTable, Table<?> childAlias, java.lang.reflect.Field relation) {
        final OneToMany otm = relation.getAnnotation(OneToMany.class);
        final boolean childHoldsFk = otm != null;
        final String fkColumn = childHoldsFk ? otm.childField() : relation.getAnnotation(ManyToOne.class).field();

        // table holding foreign key and referenced table
        final Table<?> fkTable = childHoldsFk ? childTable : parentTable;
        final Table<?> fkTableInQuery = childHoldsFk ? childAlias : parentInQuery;
        final Table<?> keyTable = childHoldsFk ? parentTable : childTable;
        final Table<?> keyTableInQuery = childHoldsFk ? parentInQuery : childAlias;

        final List<ForeignKey<?, ?>> references = ((List<ForeignKey<?, ?>>) (List) keyTable.getReferencesFrom(fkTable)).stream()
                .filter(fk -> fkColumn == null || fkColumn.isEmpty()
                        || fk.getFields().size() == 1 && fk.getFields().get(0).getName().equalsIgnoreCase(fkColumn))
                .collect(Collectors.toList());

        if (references.size() > 1) {
            throw new IllegalStateException("Ambiguous relation " + relation.getName() + " between " + parentTable.getName() + " and "
                    + childTable.getName() + ". Specify foreign key column on relation annotation.");
        }

        if (references.size() == 1) {
            final ForeignKey<?, ?> fk = references.get(0);
            final List<? extends TableField<?, ?>> fkFields = fk.getFields();
            final List<? extends TableField<?, ?>> keyFields = fk.getKey().getFields();
            Condition condition = DSL.noCondition();
            for (int i = 0; i < fkFields.size(); i++) {
                Field fkField = findField(fkTableInQuery, fkFields.get(i).getName()).orElseThrow();
                Field keyField = findField(keyTableInQuery, keyFields.get(i).getName()).orElseThrow();
                condition = condition.and(fkField.eq(keyField));
            }
            return condition;
        }

        // no foreign key metadata - fallback to annotation column and primary key
        final UniqueKey<?> primaryKey = keyTable.getPrimaryKey();
        if (fkColumn != null && !fkColumn.isEmpty() && primaryKey != null && primaryKey.getFields().size() == 1) {
            Optional<Field<?>> fkField = findField(fkTableInQuery, fkColumn);
            Optional<Field<?>> keyField = findField(keyTableInQuery, primaryKey.getFields().get(0).getName());
            if (fkField.isPresent() && keyField.isPresent()) {
                return ((Field) fkField.get()).eq(keyField.get());
            }
        }

        throw new IllegalStateException("Unable to build required filter for parent " + parentTable.getName() + " and field " + relation.getName());
    }

    /**
     * Generates list of exists conditions from child filters (relation.field).
     * <p>
     * Example roles.role:EQ:employee filter object translates to: exists (select 1 from user_role where role='employee' and user_role.user_id = user.id)
     * <p>
     * Negative filters (NEQ, NEQIC, NIN, NINIC) are translated to NOT EXISTS sub selects with positive condition, so parent rows
     * without any child relation (or with child values that are null) are returned as well.
     * Example flights.seat:NIN:[76A,76B] translates to: not exists (select 1 from reservation_flight where seat in ('76A','76B') and
     * reservation_flight.reservation_id = reservation.id)
     * <p>
     * Soft deleted child rows are ignored.
     *
     * @param clazz       parent object class
     * @param dsl         reference to DSL
     * @param parentTable parent table
     * @param operations  array of parsed operations (filters)
     * @return list of exists / not exists conditions
     * @throws UnsupportedParameterException if child filter does not match any relation or is nested more than one level
     */
    public static <R extends TableRecord> List<Condition> getExistConditions(Class<?> clazz,
                                                                            DSLContext dsl,
                                                                            Table<? extends org.jooq.Record> parentTable,
                                                                            DataOperation[] operations) {
        final List<FilterOperation> childOperations = Stream.of(operations)
                .filter(operation -> operation instanceof FilterOperation)
                .map(FilterOperation.class::cast)
                .filter(op -> op.getField() != null && op.getField().contains("."))
                .collect(Collectors.toList());

        if (childOperations.isEmpty()) {
            return new ArrayList<>();
        }

        final Map<ChildQuery, List<Condition>> childConditions = new LinkedHashMap<>();

        for (FilterOperation op : childOperations) {
            final String[] childFieldSplit = op.getField().split("\\.", -1);
            if (clazz == null || childFieldSplit.length != 2 || childFieldSplit[0].isEmpty() || childFieldSplit[1].isEmpty()) {
                throw new UnsupportedParameterException(op.getField(), op.getValue());
            }

            final java.lang.reflect.Field relation = findRelationField(clazz, childFieldSplit[0])
                    .orElseThrow(() -> new UnsupportedParameterException(op.getField(), op.getValue()));
            final Table childTable = getTable(relationClass(relation), op);

            final String operation = op.getOperation() == null ? null : op.getOperation().toUpperCase(Locale.ROOT);
            final String positiveOperation = operation == null ? null : NEGATED_CHILD_OPERATIONS.get(operation);
            //NEQ null means IS NOT NULL, keep it as exists condition
            final boolean negated = positiveOperation != null && op.getValue() != null;

            final ChildQuery childQuery = new ChildQuery(relation, childTable, negated ? op : null);
            final FilterOperation childOp = negated ? new FilterOperation(op.getField(), positiveOperation, op.getValue()) : op;

            childConditions.computeIfAbsent(childQuery, k -> new ArrayList<>()).add(buildCondition(childQuery.childAlias, childOp));
        }

        // derived tables (e.g. I18nUtil) have no key metadata, use table of the record instead
        final boolean hasKeys = parentTable.getPrimaryKey() != null || !parentTable.getReferences().isEmpty();
        final Table<?> parentKeyTable = hasKeys ? parentTable : getTable(clazz, childOperations.get(0));

        return childConditions.entrySet().stream().map(e -> {
            final ChildQuery childQuery = e.getKey();
            final List<Condition> conditions = new ArrayList<>(e.getValue());
            conditions.add(joinCondition(parentKeyTable, parentTable, childQuery.childTable, childQuery.childAlias, childQuery.relation));
            notDeletedCondition(childQuery.childAlias).ifPresent(conditions::add);

            SelectConditionStep<Record1<Integer>> subSelect = dsl.selectOne().from(childQuery.childAlias).where(conditions);
            return childQuery.negatedOperation != null ? DSL.notExists(subSelect) : DSL.exists(subSelect);
        }).collect(Collectors.toList());
    }

    public static Field getField(org.jooq.Record r, String fieldName) {
        return r.field(fieldName.toLowerCase()) != null ? r.field(fieldName.toLowerCase()) : r.field(fieldName.toUpperCase());
    }

    public static <R extends org.jooq.Record> RecordMapper<org.jooq.Record, R> to(Class<R> recordClass, DSLContext dsl) {
        return (RecordMapper<org.jooq.Record, R>) record -> {
            R result = record.into(recordClass);
            if (JooreoRecord.class.isAssignableFrom(recordClass)) {
                ((JooreoRecord) result).dsl(dsl);
            }
            return result;
        };
    }

    public static String camelToSnake(String str) {
        return str == null ? null : str.replaceAll("(?<!^|_|[A-Z])([A-Z])", "_$1").toLowerCase();
    }

    /**
     * Sub select key. Positive filters on the same relation share one EXISTS sub select, each negated filter gets its own.
     */
    private static class ChildQuery {
        final java.lang.reflect.Field relation;
        final Table childTable;
        final Table childAlias;
        final DataOperation negatedOperation;

        ChildQuery(java.lang.reflect.Field relation, Table childTable, DataOperation negatedOperation) {
            this.relation = relation;
            this.childTable = childTable;
            // alias is required for self referencing relations
            this.childAlias = childTable.as(CHILD_ALIAS);
            this.negatedOperation = negatedOperation;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ChildQuery that = (ChildQuery) o;
            return Objects.equals(relation, that.relation) && Objects.equals(childTable, that.childTable)
                    && negatedOperation == that.negatedOperation;
        }

        @Override
        public int hashCode() {
            return Objects.hash(relation, childTable, negatedOperation == null ? 0 : System.identityHashCode(negatedOperation));
        }
    }

}
