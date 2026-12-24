package com.github.gpor0.jooreo;

import org.jooq.Condition;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public class I18nUtil {

    private static final Set<String> commonProps = Set.of("id", "dc", "dm", "uc", "um", "language", "version", "deleted", "is_deleted");

    public static final Table buildSelectFields(final String language, final Table baseTable, final Table i18nTable) {

        if (language == null || i18nTable == null) {
            return baseTable;
        }

        Table b = baseTable.as("b");
        Table t = i18nTable.as("t");

        // keep column order deterministic: base table columns first (translated where available), then translation only columns
        Map<String, Field<?>> translated = Arrays.stream(t.fields()).filter(f -> !commonProps.contains(key(f)))
                .collect(Collectors.toMap(I18nUtil::key, Function.identity(), (a, c) -> a, LinkedHashMap::new));

        List<Field<?>> fields = new ArrayList<>();
        for (Field<?> baseField : b.fields()) {
            Field<?> tr = translated.remove(key(baseField));
            if (tr == null) {
                fields.add(baseField);
            } else {
                Field<Object> translatedField = (Field<Object>) tr;
                Field<Object> fallbackField = (Field<Object>) baseField;
                fields.add(DSL.coalesce(translatedField, fallbackField).as(baseField.getName()));
            }
        }
        fields.addAll(translated.values());

        Field<UUID> baseId = requiredField(b, "id").coerce(UUID.class);
        Field<UUID> translationId = requiredField(t, "id").coerce(UUID.class);
        Field<String> translationLanguage = requiredField(t, "language").coerce(String.class);

        Condition join = baseId.eq(translationId).and(translationLanguage.eq(language));
        // soft deleted translation falls back to base values
        Optional<Condition> notDeleted = Jooreo.notDeletedCondition(t);
        if (notDeleted.isPresent()) {
            join = join.and(notDeleted.get());
        }

        return DSL.select(fields).from(b).leftOuterJoin(t).on(join).asTable(baseTable.getName());
    }

    private static String key(Field<?> field) {
        return field.getName().toLowerCase(Locale.ROOT);
    }

    private static Field<?> requiredField(Table<?> table, String name) {
        return Arrays.stream(table.fields()).filter(f -> key(f).equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Table " + table.getName() + " has no column " + name));
    }

}
