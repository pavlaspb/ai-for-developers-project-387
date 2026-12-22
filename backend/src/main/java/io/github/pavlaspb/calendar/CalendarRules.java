package io.github.pavlaspb.calendar;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import io.github.pavlaspb.calendar.model.BookingWindow;
import io.github.pavlaspb.calendar.model.InvalidSlot;
import io.github.pavlaspb.calendar.model.Slot;

final class CalendarRules {
	static final ZoneId OWNER_ZONE = ZoneId.of("Europe/Belgrade");
	static final LocalTime OPEN = LocalTime.of(9, 0);
	static final LocalTime CLOSE = LocalTime.of(18, 0);
	static final int STEP_MINUTES = 15;
	static final int WINDOW_DAYS = 14;

	record Interval(Instant start, Instant end) {}

	static void validate(Instant now, Interval slot) {
		var first = now.atZone(OWNER_ZONE).toLocalDate();
		var start = slot.start().atZone(OWNER_ZONE);
		var date = start.toLocalDate();
		if (date.isBefore(first) || !date.isBefore(first.plusDays(WINDOW_DAYS))) {
			throw new InvalidTime(InvalidSlot.CodeEnum.OUTSIDE_WINDOW, "Дата за пределами окна записи.");
		}
		if (date.getDayOfWeek().getValue() > 5 || start.toLocalTime().isBefore(OPEN)
				|| slot.end().isAfter(date.atTime(CLOSE).atZone(OWNER_ZONE).toInstant())) {
			throw new InvalidTime(InvalidSlot.CodeEnum.OUTSIDE_WORKING_HOURS,
					"Выберите будний день с 09:00 до 18:00 по времени Белграда.");
		}
		if (start.getMinute() % STEP_MINUTES != 0 || start.getSecond() != 0 || start.getNano() != 0) {
			throw new InvalidTime(InvalidSlot.CodeEnum.OFF_GRID, "Выберите время начала из календаря.");
		}
	}

	static class InvalidTime extends RuntimeException {
		final InvalidSlot error;

		InvalidTime(InvalidSlot.CodeEnum code, String message) {
			this.error = new InvalidSlot(code, message);
		}
	}

	static Slot.StatusEnum status(Instant now, Interval slot, List<Interval> bookings) {
		for (var booking : bookings) {
			if (slot.start().isBefore(booking.end()) && booking.start().isBefore(slot.end())) {
				return Slot.StatusEnum.BUSY;
			}
		}
		var earliest = now.plusSeconds(30).truncatedTo(ChronoUnit.MINUTES).plus(1, ChronoUnit.HOURS);
		return slot.start().isBefore(earliest) ? Slot.StatusEnum.TOO_SOON : Slot.StatusEnum.AVAILABLE;
	}

	static BookingWindow window(Instant now, int minutes, List<Interval> bookings) {
		var first = now.atZone(OWNER_ZONE).toLocalDate();
		var limit = first.plusDays(WINDOW_DAYS);
		var slots = new ArrayList<Slot>();
		for (var date = first; date.isBefore(limit); date = date.plusDays(1)) {
			if (date.getDayOfWeek().getValue() > 5) {
				continue;
			}
			var closing = date.atTime(CLOSE).atZone(OWNER_ZONE).toOffsetDateTime();
			var start = date.atTime(OPEN).atZone(OWNER_ZONE).toOffsetDateTime();
			while (!start.plusMinutes(minutes).isAfter(closing)) {
				if (start.toInstant().isAfter(now)) {
					var end = start.plusMinutes(minutes);
					var interval = new Interval(start.toInstant(), end.toInstant());
					slots.add(new Slot(start, end, status(now, interval, bookings)));
				}
				start = start.plusMinutes(STEP_MINUTES);
			}
		}
		return new BookingWindow(OWNER_ZONE.getId(), first.atStartOfDay(OWNER_ZONE).toOffsetDateTime(),
				limit.atStartOfDay(OWNER_ZONE).toOffsetDateTime(), slots);
	}
}
