package com.github.gpor0.jooreo.operations;

import com.github.gpor0.jooreo.Jooreo;
import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;

import java.util.Locale;

/**
 * Author: gpor0
 */
public class OrderByOperation implements DataOperation {

    private String field;
    private boolean asc;

    public OrderByOperation(String field, boolean asc) {
        this.field = field;
        this.asc = asc;
    }

    public static OrderByOperation parse(String orderBy) {
        if (orderBy == null) {
            throw new ParameterSyntaxException("order", null);
        }

        String[] fieldOrderStr = orderBy.trim().split("\\s+");
        if (fieldOrderStr.length != 2) {
            throw new ParameterSyntaxException("order", orderBy);
        }

        String direction = fieldOrderStr[1].toLowerCase(Locale.ROOT);
        if (!"asc".equals(direction) && !"desc".equals(direction)) {
            throw new ParameterSyntaxException("order", orderBy);
        }

        //provides camelCase (API) to snake_case (db)
        return new OrderByOperation(Jooreo.camelToSnake(fieldOrderStr[0]), "asc".equals(direction));
    }

    public String getField() {
        return field;
    }

    public boolean isAsc() {
        return asc;
    }
}
