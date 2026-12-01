package com.github.gpor0.jooreo;

import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public class I18nUtil {

    private static final Set<String> commonProps = Set.of("id", "dc", "dm", "uc", "um", "language", "version");

    public static final Table buildSelectFields(final String language, final Table baseTable, final Table i18nTable) {

        if (language == null || i18nTable == null) {
            return baseTable;
        }

        Table b = baseTable.as("b");
        Table t = i18nTable.as("t");

        // keep column order deterministic: base table columns first (translated where available), then translation only columns
        Map<String, Field<?>> translated = Arrays.stream(t.fields()).filter(f -> !commonProps.contains(f.getName()))
                .collect(Collectors.toMap(Field::getName, Function.identity(), (a, c) -> a, LinkedHashMap::new));

        List<Field<?>> fields = new ArrayList<>();
        for (Field<?> baseField : b.fields()) {
            Field<?> tr = translated.remove(baseField.getName());
            if (tr == null) {
                fields.add(baseField);
            } else {
                Field<Object> translatedField = (Field<Object>) tr;
                Field<Object> fallbackField = (Field<Object>) baseField;
                fields.add(DSL.coalesce(translatedField, fallbackField).as(baseField.getName()));
            }
        }
        fields.addAll(translated.values());

        return DSL.select(fields).from(b)
                .leftOuterJoin(t).on(b.field("id", UUID.class).eq(t.field("id", UUID.class)).and(t.field("language", String.class).eq(language))).asTable(baseTable.getName());
    }

}
