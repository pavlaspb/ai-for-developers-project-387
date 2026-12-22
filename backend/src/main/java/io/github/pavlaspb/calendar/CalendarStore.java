package io.github.pavlaspb.calendar;

import java.text.Collator;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.github.pavlaspb.calendar.model.BookingConfirmation;
import io.github.pavlaspb.calendar.model.BookingConflict;
import io.github.pavlaspb.calendar.model.BookingDetails;
import io.github.pavlaspb.calendar.model.BookingWindow;
import io.github.pavlaspb.calendar.model.MeetingType;
import io.github.pavlaspb.calendar.model.NewBooking;
import io.github.pavlaspb.calendar.model.OwnerSchedule;
import io.github.pavlaspb.calendar.model.UpcomingBooking;
import org.springframework.stereotype.Component;

@Component
class CalendarStore {
	private final List<MeetingType> types = new ArrayList<>();

	private record Booking(NewBooking request, BookingConfirmation confirmation) {
		UpcomingBooking summary() {
			return new UpcomingBooking(confirmation.id(), confirmation.meetingTypeId(), confirmation.title(),
					confirmation.start(), confirmation.end(), request.guestName());
		}

		BookingDetails details() {
			return new BookingDetails(confirmation.id(), confirmation.meetingTypeId(), confirmation.title(),
					confirmation.start(), confirmation.end(), request.guestName(), request.guestEmail(), request.comment());
		}

		CalendarRules.Interval interval() {
			return new CalendarRules.Interval(confirmation.start().toInstant(), confirmation.end().toInstant());
		}
	}

	private final Map<UUID, Booking> bookings = new HashMap<>();
	private final Clock clock;

	CalendarStore(Clock clock) {
		this.clock = clock;
	}

	private Instant purgeExpiredAndGetNow() {
		var now = clock.instant();
		bookings.values().removeIf(booking -> !booking.confirmation().end().toInstant().isAfter(now));
		return now;
	}

	private List<CalendarRules.Interval> intervals() {
		return bookings.values().stream().map(Booking::interval).toList();
	}

	synchronized Optional<BookingWindow> slots(UUID id) {
		var now = purgeExpiredAndGetNow();
		return findType(id).map(type -> CalendarRules.window(now, type.durationMinutes().getValue().intValueExact(), intervals()));
	}

	synchronized void addMeetingType(MeetingType type) {
		purgeExpiredAndGetNow();
		types.add(type);
	}

	synchronized Optional<MeetingType> meetingType(UUID id) {
		purgeExpiredAndGetNow();
		return findType(id);
	}

	private Optional<MeetingType> findType(UUID id) {
		return types.stream().filter(type -> type.id().equals(id)).findFirst();
	}

	synchronized List<MeetingType> meetingTypes() {
		purgeExpiredAndGetNow();
		var titles = Collator.getInstance(Locale.forLanguageTag("ru"));
		titles.setStrength(Collator.SECONDARY);
		return types.stream()
				.sorted(Comparator.comparing((MeetingType type) -> type.durationMinutes().getValue())
						.thenComparing(MeetingType::title, titles))
				.toList();
	}

	synchronized OwnerSchedule schedule() {
		var serverNow = purgeExpiredAndGetNow().atZone(CalendarRules.OWNER_ZONE).toOffsetDateTime();
		var upcoming = bookings.values().stream().map(Booking::summary)
				.sorted(Comparator.comparing(UpcomingBooking::start)).toList();
		return new OwnerSchedule(CalendarRules.OWNER_ZONE.getId(), serverNow, upcoming);
	}

	synchronized Optional<BookingDetails> booking(UUID id) {
		purgeExpiredAndGetNow();
		return bookings.values().stream().filter(b -> b.confirmation().id().equals(id))
				.findFirst().map(Booking::details);
	}

	synchronized BookingConfirmation book(UUID key, NewBooking input) {
		var now = purgeExpiredAndGetNow();
		var request = BookingInput.validated(input);
		var existing = bookings.get(key);
		if (existing != null) {
			if (existing.request().equals(request)) {
				return existing.confirmation();
			}
			throw new Conflict(BookingConflict.CodeEnum.IDEMPOTENCY_KEY_REUSED,
					"С этим ключом уже подтверждена другая запись.");
		}
		var type = findType(request.meetingTypeId()).orElseThrow(UnknownType::new);
		var start = request.start().atZoneSameInstant(CalendarRules.OWNER_ZONE).toOffsetDateTime();
		var end = start.plusMinutes(type.durationMinutes().getValue().intValueExact());
		var slot = new CalendarRules.Interval(start.toInstant(), end.toInstant());
		CalendarRules.validate(now, slot);
		if (!slot.start().isAfter(now)) {
			throw new Conflict(BookingConflict.CodeEnum.SLOT_STARTED, "Время начала звонка уже наступило.");
		}
		switch (CalendarRules.status(now, slot, intervals())) {
			case BUSY -> throw new Conflict(BookingConflict.CodeEnum.SLOT_BUSY, "Это время уже заняли, выберите другое");
			case TOO_SOON -> throw new Conflict(BookingConflict.CodeEnum.TOO_SOON,
					"Записаться можно минимум за час до начала");
			case AVAILABLE -> { }
		}
		var confirmation = new BookingConfirmation(UUID.randomUUID(), type.id(), type.title(), start, end);
		bookings.put(key, new Booking(request, confirmation));
		return confirmation;
	}

	synchronized MeetingType createMeetingType(String title, String description, MeetingType.DurationMinutesEnum duration) {
		purgeExpiredAndGetNow();
		if (types.stream().anyMatch(type -> type.title().equalsIgnoreCase(title) && type.durationMinutes() == duration)) {
			throw new DuplicateMeetingTypeException();
		}
		var type = new MeetingType(nextId(), title, description, duration);
		types.add(type);
		return type;
	}

	private UUID nextId() {
		while (true) {
			UUID id = UUID.randomUUID();
			if (types.stream().noneMatch(type -> type.id().equals(id))) {
				return id;
			}
		}
	}

	static class Conflict extends RuntimeException {
		final BookingConflict error;

		Conflict(BookingConflict.CodeEnum code, String message) {
			this.error = new BookingConflict(code, message);
		}
	}

	static class UnknownType extends RuntimeException {}

	static class DuplicateMeetingTypeException extends RuntimeException {}
}
