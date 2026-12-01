package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.converters.BooleanConverter;
import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Author: gpor0
 */
public class JooreoTest {

    @Test
    public void camelToSnake() {
        String dateCreated = Jooreo.camelToSnake("dateCreated");

        Assertions.assertEquals("date_created", dateCreated);
    }

    @Test
    public void filterParseKeepsColonsInValue() {
        FilterOperation filter = FilterOperation.parse("dm:EQ:2026-12-01T10:15:30");

        Assertions.assertEquals("dm", filter.getField());
        Assertions.assertEquals("EQ", filter.getOperation());
        Assertions.assertEquals("2026-12-01T10:15:30", filter.getValue());
    }

    @Test
    public void filterParseWithoutValue() {
        FilterOperation filter = FilterOperation.parse("dm:ISNULL");

        Assertions.assertNull(filter.getValue());
        Assertions.assertThrows(ParameterSyntaxException.class, () -> FilterOperation.parse("dm"));
    }

    @Test
    public void orderByParse() {
        OrderByOperation order = OrderByOperation.parse("firstName  DESC");

        Assertions.assertEquals("first_name", order.getField());
        Assertions.assertFalse(order.isAsc());
        Assertions.assertThrows(ParameterSyntaxException.class, () -> OrderByOperation.parse("firstName ascending"));
    }

    @Test
    public void booleanConverterKeepsNull() {
        BooleanConverter converter = new BooleanConverter();

        Assertions.assertNull(converter.from(null));
        Assertions.assertNull(converter.to(null));
        Assertions.assertTrue(converter.from((byte) 1));
        Assertions.assertEquals((byte) 0, converter.to(false));
    }

    @Test
    public void camelToSnakeComplex() {
        String dateCreated = Jooreo.camelToSnake("lastDateCreated");

        Assertions.assertEquals("last_date_created", dateCreated);
    }


}
