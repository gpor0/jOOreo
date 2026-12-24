package com.github.gpor0.jooreo;

import org.jooq.DSLContext;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public class I18nUtilTest {

    @Test
    public void shouldNotTakeDeletedFromTranslation() {
        for (String quote : new String[]{"", "\""}) {
            // unquoted names are upper case in H2, quoted names stay lower case
            try (org.jooq.CloseableDSLContext dsl = DSL.using("jdbc:h2:mem:")) {
                String q = quote;
                dsl.execute("create table item (#id# uuid primary key, #name# varchar, #deleted# int)".replace("#", q));
                dsl.execute("create table item_i18n (#id# uuid, #language# varchar, #name# varchar, #deleted# int)".replace("#", q));
                UUID deletedItem = new UUID(0, 1);
                UUID activeItem = new UUID(0, 2);
                dsl.execute("insert into item values (?, 'one', 1), (?, 'two', 0)", deletedItem, activeItem);
                dsl.execute("insert into item_i18n values (?, 'en', 'one-en', 0), (?, 'en', 'two-en', 1)", deletedItem, activeItem);

                Table<?> translated = I18nUtil.buildSelectFields("en", table(dsl, "ITEM"), table(dsl, "ITEM_I18N"));
                var rows = dsl.selectFrom(translated).where(Jooreo.notDeletedCondition(translated).orElseThrow()).fetch();

                assertEquals(1, rows.size());
                assertEquals(activeItem, rows.get(0).get(0));
                assertEquals("two", rows.get(0).get(1), "Deleted translation should not be used");
            }
        }
    }

    private static Table<?> table(DSLContext dsl, String name) {
        return dsl.meta().getTables(name).stream().findFirst().orElseThrow();
    }
}
