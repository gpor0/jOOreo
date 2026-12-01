package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.converters.BooleanConverter;
import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;
import org.jooq.impl.SQLDataType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.*;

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
    public void convertLocalDate() {
        final LocalDate expected = LocalDate.of(2024, 3, 15);
        final long epoch = LocalDateTime.of(2024, 3, 15, 10, 15, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATE, "2024-03-15"));
        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATE, " 2024-03-15 "));
        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATE, "2024-03-15T10:15:30"));
        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATE, String.valueOf(epoch)));
        Assertions.assertEquals(LocalDate.ofInstant(Instant.parse("2024-03-15T10:15:30Z"), ZoneId.systemDefault()),
                Jooreo.convertToFieldType(SQLDataType.LOCALDATE, "2024-03-15T10:15:30Z"));
    }

    @Test
    public void convertLocalDateTime() {
        final LocalDateTime expected = LocalDateTime.of(2024, 3, 15, 10, 15, 30);
        final long epoch = expected.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        final String zoned = expected.atZone(ZoneId.systemDefault()).toOffsetDateTime().toString();

        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATETIME, "2024-03-15T10:15:30"));
        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATETIME, String.valueOf(epoch)));
        Assertions.assertEquals(expected, Jooreo.convertToFieldType(SQLDataType.LOCALDATETIME, zoned));
        Assertions.assertEquals(LocalDateTime.of(2024, 3, 15, 0, 0),
                Jooreo.convertToFieldType(SQLDataType.LOCALDATETIME, "2024-03-15"));
    }

    @Test
    public void convertOffsetDateTimeAndInstant() {
        final Instant instant = Instant.parse("2024-03-15T09:15:30Z");

        Assertions.assertEquals(OffsetDateTime.of(2024, 3, 15, 10, 15, 30, 0, ZoneOffset.ofHours(1)),
                Jooreo.convertToFieldType(SQLDataType.OFFSETDATETIME, "2024-03-15T10:15:30+01:00"));
        Assertions.assertEquals(instant.atOffset(ZoneOffset.UTC),
                Jooreo.convertToFieldType(SQLDataType.OFFSETDATETIME, String.valueOf(instant.toEpochMilli())));
        Assertions.assertEquals(instant, Jooreo.convertToFieldType(SQLDataType.INSTANT, "2024-03-15T10:15:30+01:00"));
        Assertions.assertEquals(instant, Jooreo.convertToFieldType(SQLDataType.INSTANT, String.valueOf(instant.toEpochMilli())));
        Assertions.assertEquals(Timestamp.from(instant), Jooreo.convertToFieldType(SQLDataType.TIMESTAMP, "2024-03-15T09:15:30Z"));
    }

    @Test
    public void convertInvalidDate() {
        Assertions.assertThrows(RuntimeException.class, () -> Jooreo.convertToFieldType(SQLDataType.LOCALDATE, "15.03.2024"));
        Assertions.assertThrows(RuntimeException.class, () -> Jooreo.convertToFieldType(SQLDataType.LOCALDATE, "2024-13-01"));
        Assertions.assertThrows(RuntimeException.class, () -> Jooreo.convertToFieldType(SQLDataType.LOCALDATETIME, "2024-03-15Tbad"));
    }

    @Test
    public void camelToSnakeComplex() {
        String dateCreated = Jooreo.camelToSnake("lastDateCreated");

        Assertions.assertEquals("last_date_created", dateCreated);
    }


}
