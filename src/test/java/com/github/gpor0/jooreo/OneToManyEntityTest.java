package com.github.gpor0.jooreo;

import com.github.gpor0.jooreo.exceptions.UnsupportedParameterException;
import com.github.gpor0.jooreo.operations.DataOperation;
import com.github.gpor0.jooreo.operations.FilterOperation;
import com.github.gpor0.jooreo.test.support.JooreoTest;
import com.github.gpor0.jooreo.test.support.records.CustomerRecord;
import com.github.gpor0.jooreo.test.support.records.FlightRecord;
import com.github.gpor0.jooreo.test.support.records.ReservationFlightRecord;
import com.github.gpor0.jooreo.test.support.records.ReservationRecord;
import com.github.gpor0.jooreo.test.support.repositories.CustomerRepository;
import com.github.gpor0.jooreo.test.support.repositories.FlightRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationFlightRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationFlightWithDeletedRepository;
import com.github.gpor0.jooreo.test.support.repositories.ReservationRepository;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.EnableWeld;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Author: gpor0
 */
@EnableWeld
public class OneToManyEntityTest extends JooreoTest {

    @Inject
    CustomerRepository customerRepository;

    @Inject
    ReservationRepository reservationRepository;

    @Inject
    ReservationFlightRepository reservationFlightRepository;

    @Inject
    ReservationFlightWithDeletedRepository reservationFlightWithDeletedRepository;

    @Inject
    FlightRepository flightRepository;

    @Test
    public void shouldReturnFilteredResults() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");

        //todo support oneToOne
        DataOperation filter = new FilterOperation("code", "EQ", "R192");
        //get reservation
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, filter);

        assertNotNull(reservations, "Returned query result should not be null");
        assertEquals(1L, reservations.getTotalCount(), "Total count of filtered result should match");
        List<ReservationRecord> reservationRecords = reservations.stream().collect(Collectors.toList());
        assertEquals(2, reservationRecords.get(0).getFlights().size(), "Returned count of children does not match persisted state");
    }

    @Test
    public void shouldReturnAllChildren() {

        UUID reservationId = populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");

        //get reservation
        ReservationRecord reservation = reservationRepository.getById(reservationId);

        assertNotNull(reservation, "Returned reservation result should not be null");
        assertNotNull(reservation.getCustomer(), "Returned customer result should not be null");
        assertEquals("Lauren", reservation.getCustomer().getFirstName(), "Returned customer firstName result should match");
        assertNotNull(reservation.getFlights(), "Returned flights result should not be null");
        assertEquals(2, reservation.getFlights().size(), "Returned flights count should match");

        FlightRecord laureensFlight =
                reservation.getFlights().stream().map(ReservationFlightRecord::getFlight).filter(f -> "EK319".equals(f.getCode())).findFirst().orElse(null);
        assertNotNull(laureensFlight, "Laureens flight not returned");

        FlightRecord marshasFlight =
                reservation.getFlights().stream().map(ReservationFlightRecord::getFlight).filter(f -> "EK319".equals(f.getCode())).findFirst().orElse(null);
        assertNotNull(marshasFlight, "Marshas flight not returned");
    }

    @Test
    public void shouldReturnRowsWithChildrenFilter() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");

        DataOperation childFilter = new FilterOperation("flights.seat", "EQ", "76A");
        //get reservation
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, childFilter);

        assertNotNull(reservations, "Returned query result should not be null");
        assertEquals(1L, reservations.getTotalCount(), "Total count of filtered result should match");
        List<ReservationRecord> reservationRecords = reservations.stream().collect(Collectors.toList());
        assertEquals(2, reservationRecords.get(0).getFlights().size(), "Returned count of children does not match persisted state");
    }

    @Test
    public void shouldReturnRowsWithChildrenNinFilter() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");
        populate("Seat", "Without", "R193", "EK318", "EK312", null, null);

        DataOperation childFilter = new FilterOperation("flights.seat", "NIN", "[76A,76B]");
        DataOperation nameFilter = new FilterOperation("customer.firstName", "IN", "[Lauren,Marsha,Seat]");
        //get reservation
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, childFilter, nameFilter);

        assertNotNull(reservations, "Returned query result should not be null");
        assertEquals(2L, reservations.getTotalCount(), "Total count of filtered result should match");
        List<ReservationRecord> reservationRecords = reservations.stream().collect(Collectors.toList());
        assertTrue(reservationRecords.stream().filter(r -> "Marsha".equals(r.getCustomer().getFirstName())).findFirst().isPresent(), "Returned reservation should contain Marsha");
        assertTrue(reservationRecords.stream().filter(r -> "Seat".equals(r.getCustomer().getFirstName())).findFirst().isPresent(), "Returned reservation should contain Seat");
    }

    @Test
    public void shouldReturnRowsWithChildrenNinicFilter() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");
        populate("Seat", "Without", "R194", "EK318", "EK312", null, null);

        DataOperation childFilter = new FilterOperation("flights.seat", "NINIC", "[76a,76B]");
        //get reservation
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, childFilter);

        assertNotNull(reservations, "Returned query result should not be null");
        assertEquals(2L, reservations.getTotalCount(), "Total count of filtered result should match");
        List<ReservationRecord> reservationRecords = reservations.stream().collect(Collectors.toList());
        assertTrue(reservationRecords.stream().anyMatch(r -> "Marsha".equals(r.getCustomer().getFirstName())), "Returned reservation should contain Marsha");
        assertTrue(reservationRecords.stream().anyMatch(r -> "Seat".equals(r.getCustomer().getFirstName())), "Returned reservation should contain Seat");
    }

    @Test
    public void shouldReturnRowsWithChildrenNeqFilter() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");

        DataOperation childFilter = new FilterOperation("flights.seat", "NEQ", "76A");
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, childFilter);

        assertEquals(1L, reservations.getTotalCount(), "Reservation having seat 76A should be excluded");
        assertEquals("R193", reservations.stream().findFirst().orElseThrow().getCode());
    }

    @Test
    public void shouldTrimListItems() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");
        populate("Marsha", "May", "R193", "EK318", "EK312", "75C", "75D");

        DataOperation childFilter = new FilterOperation("flights.seat", "IN", "[76A, 75C]");
        Queried<ReservationRecord> reservations = reservationRepository.getPaginatedByOperations(null, null, childFilter);

        assertEquals(2L, reservations.getTotalCount(), "List items should be trimmed");
    }

    @Test
    public void shouldIgnoreSoftDeletedChildren() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");

        ReservationFlightRecord seat76A = reservationFlightRepository.getPaginatedByOperations(null, null,
                new FilterOperation("seat", "EQ", "76A")).stream().findFirst().orElseThrow();
        reservationFlightRepository.delete(seat76A);

        assertEquals(1L, reservationFlightRepository.getAll().getTotalCount(), "getAll should not return soft deleted rows");
        assertEquals(1L, reservationFlightRepository.getPaginatedByOperations(null, null).getTotalCount(),
                "Paginated query should not return soft deleted rows");

        assertEquals(0L, reservationRepository.getPaginatedByOperations(null, null,
                new FilterOperation("flights.seat", "EQ", "76A")).getTotalCount(), "Soft deleted child should not match");
        assertEquals(1L, reservationRepository.getPaginatedByOperations(null, null,
                new FilterOperation("flights.seat", "NIN", "[76A]")).getTotalCount(), "Soft deleted child should not exclude parent");
    }

    @Test
    public void shouldReturnSoftDeletedRowsWhenDeletedFilterIsAllowed() {

        populateWithDeletedSeat76A();

        Queried<ReservationFlightRecord> deleted = reservationFlightWithDeletedRepository.getPaginatedByOperations(null, null,
                new FilterOperation("deleted", "EQ", "1"));
        assertEquals(1L, deleted.getTotalCount(), "Only soft deleted row should be returned");
        assertEquals("76A", deleted.stream().findFirst().orElseThrow().getSeat());

        assertEquals(2L, reservationFlightWithDeletedRepository.getPaginatedByOperations(null, null,
                new FilterOperation("deleted", "IN", "[0,1]")).getTotalCount(), "Deleted and active rows should be returned");

        assertEquals(1L, reservationFlightWithDeletedRepository.getPaginatedByOperations(null, null).getTotalCount(),
                "Soft deleted rows should not be returned without explicit filter");
        assertEquals(0L, reservationFlightWithDeletedRepository.getPaginatedByOperations(null, null,
                new FilterOperation("seat", "EQ", "76A")).getTotalCount(), "Filter on other column should not return soft deleted rows");
    }

    @Test
    public void shouldSupportBooleanValuesInDeletedFilter() {

        populateWithDeletedSeat76A();

        assertEquals(List.of("76A"), seatsByFilter(FilterOperation.parse("deleted:EQ:true")));
        assertEquals(List.of("76B"), seatsByFilter(FilterOperation.parse("deleted:EQ:false")));
        assertEquals(List.of("76B"), seatsByFilter(FilterOperation.parse("deleted:NEQ:true")));
        assertEquals(List.of("76A", "76B"), seatsByFilter(FilterOperation.parse("deleted:IN:[true,false]")));

        assertEquals(List.of("76A"), seatsByFilter(new FilterOperation("deleted", "EQ", true)));
        assertEquals(List.of("76B"), seatsByFilter(new FilterOperation("deleted", "EQ", false)));
    }

    private List<String> seatsByFilter(FilterOperation filter) {
        return reservationFlightWithDeletedRepository.getPaginatedByOperations(null, null, filter).stream()
                .map(ReservationFlightRecord::getSeat).sorted().collect(Collectors.toList());
    }

    @Test
    public void shouldNotReturnSoftDeletedRowsWithDeletedFilterByDefault() {

        populateWithDeletedSeat76A();

        assertEquals(0L, reservationFlightRepository.getPaginatedByOperations(null, null,
                new FilterOperation("deleted", "EQ", "1")).getTotalCount(), "Soft deleted rows should not be reachable by default");
        assertEquals(1L, reservationFlightRepository.getPaginatedByOperations(null, null,
                new FilterOperation("deleted", "IN", "[0,1]")).getTotalCount(), "Only active rows should be returned by default");
    }

    @Test
    public void shouldRejectUnknownRelationFilter() {

        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");

        assertThrows(UnsupportedParameterException.class, () -> reservationRepository.getPaginatedByOperations(null, null,
                new FilterOperation("flight.seat", "EQ", "76A")));
        assertThrows(UnsupportedParameterException.class, () -> reservationRepository.getPaginatedByOperations(null, null,
                new FilterOperation("flights.flight.code", "EQ", "EK319")));
        assertThrows(UnsupportedParameterException.class, () -> reservationRepository.getPaginatedByOperations(null, null,
                new FilterOperation("flights.unknown", "EQ", "EK319")));
    }

    @Test
    public void shouldReturnRowsWithRecursiveFilter() {

        //todo support
        DataOperation childFilter = new FilterOperation("flights.flight.code", "EQ", "EK319");
    }

    private void populateWithDeletedSeat76A() {
        populate("Lauren", "May", "R192", "EK318", "EK319", "76A", "76B");

        ReservationFlightRecord seat76A = reservationFlightRepository.getPaginatedByOperations(null, null,
                new FilterOperation("seat", "EQ", "76A")).stream().findFirst().orElseThrow();
        reservationFlightRepository.delete(seat76A);
    }

    private UUID populate(String firstName, String lastName, String reservationCode, String firstCode, String secondCode, String firstSeat,
                          String secondSeat) {
        CustomerRecord customer = new CustomerRecord();
        customer.setFirstName(firstName);
        customer.setLastName(lastName);
        customerRepository.create(customer);

        ReservationRecord reservationRecord = new ReservationRecord();
        reservationRecord.setCustomerId(customer.getId());
        reservationRecord.setCode(reservationCode);
        reservationRepository.create(reservationRecord);

        FlightRecord flightRecord = flightRepository.getByCode(secondCode);
        if (flightRecord == null) {
            flightRecord = new FlightRecord();
            flightRecord.setCode(firstCode);
            flightRepository.create(flightRecord);
        }

        FlightRecord flightRecord2 = flightRepository.getByCode(secondCode);
        if (flightRecord2 == null) {
            flightRecord2 = new FlightRecord();
            flightRecord2.setCode(secondCode);
            flightRepository.create(flightRecord2);
        }

        if (firstSeat != null) {
            ReservationFlightRecord reservationFlightRecord = new ReservationFlightRecord();
            reservationFlightRecord.setReservationId(reservationRecord.getId());
            reservationFlightRecord.setSeat(firstSeat);
            reservationFlightRecord.setFlightId(flightRecord.getId());
            reservationFlightRepository.create(reservationFlightRecord);
        }

        if (secondSeat != null) {
            ReservationFlightRecord reservationFlightRecord2 = new ReservationFlightRecord();
            reservationFlightRecord2.setReservationId(reservationRecord.getId());
            reservationFlightRecord2.setSeat(secondSeat);
            reservationFlightRecord2.setFlightId(flightRecord2.getId());
            reservationFlightRepository.create(reservationFlightRecord2);
        }

        return reservationRecord.getId();
    }

}
