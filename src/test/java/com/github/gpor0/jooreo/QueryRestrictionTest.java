package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.exceptions.ParameterSyntaxException;
import com.github.gpor0.jooreo.exceptions.UnsupportedParameterException;
import com.github.gpor0.jooreo.operations.DataOperation;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.operations.OrderByOperation;
import com.github.gpor0.jooreo.test.support.JooreoTest;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import com.github.gpor0.jooreo.test.support.records.ReservationRecord;
import com.github.gpor0.jooreo.test.support.repositories.CustomerRepository;
import com.github.gpor0.jooreo.test.support.repositories.CustomerSelectAllRepository;
import com.github.gpor0.jooreo.test.support.repositories.CustomerWithReservationRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationFlightWithDeletedRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationRepository;
import com.github.gpor0.jooreo.test.support.repositories.RestrictedReservationRepository;
import com.github.gpor0.jooreo.test.support.repositories.TranslatedReservationRepository;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.EnableWeld;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.github.gpor0.jooreo.dao.records.Tables.FLIGHT;
import static com.github.gpor0.jooreo.dao.records.Tables.RESERVATION_FLIGHT;
import static com.github.gpor0.jooreo.dao.records.Tables.RESERVATION_I18N;
import static org.junit.jupiter.api.Assertions.*;

@EnableWeld
public class QueryRestrictionTest extends JooreoTest {

    @Inject
    DSLContext dsl;

    @Inject
    CustomerRepository customerRepository;

    @Inject
    CustomerWithReservationRepository customerWithReservationRepository;

    @Inject
    CustomerSelectAllRepository customerSelectAllRepository;

    @Inject
    ReservationRepository reservationRepository;

    @Inject
    RestrictedReservationRepository restrictedRepository;

    @Inject
    TranslatedReservationRepository translatedRepository;

    @Inject
    ReservationFlightWithDeletedRepository flightWithDeletedRepository;

    /**
     * Server side condition implemented as subclass.
     */
    private static class CodeFilter extends FilterOperation {
        CodeFilter(String code) {
            super("code", "EQ", code);
        }
    }

    @Test
    public void shouldRejectFieldsThatAreNotAllowed() {
        createReservations("A", "B");

        assertEquals(1L, count(filter("code:EQ:A")));
        assertEquals(2L, count(filter("customer.firstName:EQ:Lauren")));
        assertEquals(2L, count(filter("customerId:ISNOTNULL"), new OrderByOperation("code", true)));

        assertThrows(UnsupportedParameterException.class, () -> count(filter("uc:ISNOTNULL")));
        assertThrows(UnsupportedParameterException.class, () -> count(filter("customer.lastName:LIKE:M*")));
        assertThrows(UnsupportedParameterException.class, () -> count(new OrderByOperation("customerId", true)));
    }

    @Test
    public void shouldNotRestrictServerSideOperations() {
        createReservations("A", "B");

        assertEquals(1L, restrictedRepository.getPaginatedByOperations(null, null, new DataOperation[]{filter("code:EQ:A")},
                filter("customer.lastName:EQ:May"), filter("uc:ISNOTNULL"), filter("code:IN:[A,B,C,D]")).getTotalCount());
    }

    @Test
    public void shouldEnforceLimits() {
        createReservations("A", "B");

        assertEquals(2L, restrictedRepository.getPaginatedByOperations(0, 10).getTotalCount());
        assertEquals(2, restrictedRepository.getPaginatedByOperations(null, null).stream().count());
        assertThrows(ParameterSyntaxException.class, () -> restrictedRepository.getPaginatedByOperations(0, 11));
        assertThrows(ParameterSyntaxException.class, () -> restrictedRepository.getPaginatedByOperations(0, -1));
        assertThrows(ParameterSyntaxException.class, () -> restrictedRepository.getPaginatedByOperations(-1, 10));
        assertThrows(ParameterSyntaxException.class, () -> reservationRepository.getPaginatedByOperations(0, Integer.MAX_VALUE));

        FilterOperation f = filter("code:EQ:A");
        assertEquals(1L, count(f, f, f));
        assertThrows(ParameterSyntaxException.class, () -> count(f, f, f, f));

        assertEquals(2L, count(filter("code:IN:[A,B]")));
        assertThrows(ParameterSyntaxException.class, () -> count(filter("code:IN:[A,B,C]")));

        assertEquals(1L, count(filter("code:LIKE:*A*")));
        assertThrows(ParameterSyntaxException.class, () -> count(filter("code:LIKE:*A*B*")));
    }

    @Test
    public void shouldApplySubclassedAndRejectUnknownOperations() {
        createReservations("A", "B");

        assertEquals(1L, reservationRepository.getPaginatedByOperations(null, null, new DataOperation[0], new CodeFilter("A")).getTotalCount());
        assertThrows(IllegalArgumentException.class,
                () -> reservationRepository.getPaginatedByOperations(null, null, new DataOperation[0], new DataOperation() {
                }));
    }

    @Test
    public void shouldApplySubclassedDeletedFilter() {
        createFlight(createReservations("A").get(0), "1A", 0);
        createFlight(createReservations("B").get(0), "1B", 1);

        assertEquals(List.of("1A"), flightWithDeletedRepository.getPaginatedByOperations(null, null,
                new FilterOperation("deleted", "EQ", "0") {
                }).stream().map(r -> r.getSeat()).collect(Collectors.toList()));
    }

    @Test
    public void shouldQueryTranslatedTable() {
        List<UUID> ids = createReservations("A", "B", "C");
        translate(ids.get(0), "A-en", 0);
        translate(ids.get(1), "B-en", 1);
        createFlight(ids.get(0), "1A", 0);

        List<String> codes = translatedRepository.getPaginatedByOperations(null, null, new OrderByOperation("code", true)).stream()
                .map(ReservationRecord::getCode).collect(Collectors.toList());
        assertEquals(List.of("A-en", "B", "C"), codes, "Deleted translation should fall back to base value");

        List<ReservationRecord> byChild = translatedRepository.getPaginatedByOperations(null, null, filter("flights.seat:EQ:1A")).stream()
                .collect(Collectors.toList());
        assertEquals(1, byChild.size());
        assertEquals(ids.get(0), byChild.get(0).getId());
        assertEquals(3L, translatedRepository.getPaginatedByOperations(null, null, filter("customer.firstName:EQ:Lauren")).getTotalCount());
    }

    @Test
    public void shouldPageInPrimaryKeyOrder() {
        // inserted in descending order of id, so insertion order does not match
        for (int i = 9; i > 0; i--) {
            CustomerRecord customer = createCustomer(new UUID(0, i));
            ReservationRecord reservation = new ReservationRecord();
            reservation.setId(new UUID(0, i));
            reservation.setCustomerId(customer.getId());
            reservation.setCode("R" + i);
            reservationRepository.create(reservation);
        }

        for (int i = 1; i < 10; i++) {
            assertEquals(new UUID(0, i), translatedRepository.getPaginatedByOperations(i - 1, 1).stream().findFirst().orElseThrow().getId());
            assertEquals(new UUID(0, i), customerWithReservationRepository.getPaginatedByOperations(i - 1, 1).stream().findFirst().orElseThrow().getId());
        }
    }

    @Test
    public void shouldOrderCustomSelectWithoutExplicitFields() {
        for (int i = 3; i > 0; i--) {
            createCustomer(new UUID(0, i));
        }

        assertEquals(List.of(new UUID(0, 1), new UUID(0, 2), new UUID(0, 3)), customerSelectAllRepository.getPaginatedByOperations(null, null)
                .stream().map(CustomerRecord::getId).collect(Collectors.toList()));
    }

    private long count(DataOperation... operations) {
        return restrictedRepository.getPaginatedByOperations(null, null, operations).getTotalCount();
    }

    private static FilterOperation filter(String filter) {
        return FilterOperation.parse(filter);
    }

    private CustomerRecord createCustomer(UUID id) {
        CustomerRecord customer = new CustomerRecord();
        customer.setId(id);
        customer.setFirstName("Lauren");
        customer.setLastName("May");
        customerRepository.create(customer);
        return customer;
    }

    private List<UUID> createReservations(String... codes) {
        CustomerRecord customer = createCustomer(UUIDv7.randomUUID());
        return List.of(codes).stream().map(code -> {
            ReservationRecord reservation = new ReservationRecord();
            reservation.setCustomerId(customer.getId());
            reservation.setCode(code);
            reservationRepository.create(reservation);
            return reservation.getId();
        }).collect(Collectors.toList());
    }

    private void translate(UUID id, String code, int deleted) {
        dsl.insertInto(RESERVATION_I18N).set(RESERVATION_I18N.ID, id).set(RESERVATION_I18N.LANGUAGE, "en")
                .set(RESERVATION_I18N.CODE, code).set(RESERVATION_I18N.DELETED, deleted).execute();
    }

    private void createFlight(UUID reservationId, String seat, int deleted) {
        UUID flightId = UUIDv7.randomUUID();
        dsl.insertInto(FLIGHT).set(FLIGHT.ID, flightId).set(FLIGHT.CODE, "EK1").set(FLIGHT.UC, flightId).set(FLIGHT.UM, flightId).execute();
        dsl.insertInto(RESERVATION_FLIGHT).set(RESERVATION_FLIGHT.ID, UUIDv7.randomUUID())
                .set(RESERVATION_FLIGHT.RESERVATION_ID, reservationId).set(RESERVATION_FLIGHT.FLIGHT_ID, flightId)
                .set(RESERVATION_FLIGHT.SEAT, seat).set(RESERVATION_FLIGHT.DELETED, deleted)
                .set(RESERVATION_FLIGHT.UC, flightId).set(RESERVATION_FLIGHT.UM, flightId).execute();
    }
}
