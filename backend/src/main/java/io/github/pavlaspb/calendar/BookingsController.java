package io.github.pavlaspb.calendar;

import java.util.UUID;

import io.github.pavlaspb.calendar.api.BookingsApi;
import io.github.pavlaspb.calendar.model.BookingConfirmation;
import io.github.pavlaspb.calendar.model.BookingConflict;
import io.github.pavlaspb.calendar.model.BookingDetails;
import io.github.pavlaspb.calendar.model.BookingNotFound;
import io.github.pavlaspb.calendar.model.InvalidSlot;
import io.github.pavlaspb.calendar.model.NewBooking;
import io.github.pavlaspb.calendar.model.OwnerSchedule;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;

@RestController
record BookingsController(CalendarStore calendar) implements BookingsApi {
	@Override
	public ResponseEntity<BookingConfirmation> createBooking(UUID key, NewBooking request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(calendar.book(key, request));
	}

	@Override
	public ResponseEntity<OwnerSchedule> listBookings() {
		return ResponseEntity.ok(calendar.schedule());
	}

	@Override
	public ResponseEntity<BookingDetails> getBooking(UUID id) {
		return ResponseEntity.ok(calendar.booking(id).orElseThrow(UnknownBooking::new));
	}

	private static class UnknownBooking extends RuntimeException {}

	@ExceptionHandler(UnknownBooking.class)
	ResponseEntity<BookingNotFound> unknownBooking() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
				new BookingNotFound(BookingNotFound.CodeEnum.BOOKING_NOT_FOUND, "Запись не найдена"));
	}

	@ExceptionHandler
	ResponseEntity<InvalidSlot> invalidSlot(CalendarRules.InvalidTime invalid) {
		return ResponseEntity.badRequest().body(invalid.error);
	}

	@ExceptionHandler
	ResponseEntity<BookingConflict> conflict(CalendarStore.Conflict conflict) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(conflict.error);
	}
}
