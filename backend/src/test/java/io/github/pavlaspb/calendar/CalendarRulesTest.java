package io.github.pavlaspb.calendar;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class CalendarRulesTest {
	@ParameterizedTest
	@CsvSource({
			"2027-03-01T22:59:59Z, 2027-03-01, 2027-03-15, 336",
			"2027-03-01T23:00:00Z, 2027-03-02, 2027-03-16, 336",
			"2027-03-22T07:00:00Z, 2027-03-22, 2027-04-05, 335",
			"2027-10-25T07:00:00Z, 2027-10-25, 2027-11-08, 337"
	})
	void coversFourteenBelgradeDates(Instant now, LocalDate start, LocalDate end, long hours) {
		var window = CalendarRules.window(now, 30, List.of());
		assertThat(window.windowStart().toLocalDateTime()).isEqualTo(start.atStartOfDay());
		assertThat(window.windowEnd().toLocalDateTime()).isEqualTo(end.atStartOfDay());
		assertThat(Duration.between(window.windowStart(), window.windowEnd())).isEqualTo(Duration.ofHours(hours));
	}

	@ParameterizedTest
	@CsvSource({"15, 36, 17:45", "30, 35, 17:30", "45, 34, 17:15", "60, 33, 17:00"})
	void allWeekdaysUseQuarterHourStartsUntilClosing(int minutes, int daily, String lastStart) {
		var slots = CalendarRules.window(Instant.parse("2027-03-22T07:00:00Z"), minutes, List.of()).slots();
		assertThat(slots).hasSize(10 * daily);
		assertThat(slots.getFirst().start()).isEqualTo("2027-03-22T09:00:00+01:00");
		assertThat(slots.get(1).start()).isEqualTo("2027-03-22T09:15:00+01:00");
		assertThat(slots.get(daily * 5).start()).isEqualTo("2027-03-29T09:00:00+02:00");
		assertThat(slots.getLast().start()).isEqualTo("2027-04-02T" + lastStart + ":00+02:00");
		assertThat(slots.getLast().end()).isEqualTo("2027-04-02T18:00:00+02:00");
	}

	@ParameterizedTest
	@CsvSource({
			"2027-03-05T07:59:59Z, 09:00, AVAILABLE",
			"2027-03-05T08:00:00Z, 09:15, AVAILABLE",
			"2027-03-05T08:00:29Z, 09:15, AVAILABLE",
			"2027-03-05T08:00:30Z, 09:15, TOO_SOON"
	})
	void onlyRoundsForTheHourOfNotice(Instant now, String first, String atTen) {
		var slots = CalendarRules.window(now, 30, List.of()).slots();
		assertThat(slots.getFirst().start()).isEqualTo("2027-03-05T" + first + ":00+01:00");
		assertThat(slots.getFirst().status().name()).isEqualTo("TOO_SOON");
		assertThat(slots.stream().filter(slot -> slot.start().getHour() == 10).findFirst().orElseThrow()
				.status().name()).isEqualTo(atTen);
	}

	@ParameterizedTest
	@CsvSource({
			"08:30, 09:00, AVAILABLE", "09:00, 10:00, BUSY", "09:15, 09:45, BUSY",
			"08:45, 10:15, BUSY", "08:45, 09:15, BUSY", "09:45, 10:15, BUSY", "10:00, 10:30, AVAILABLE"
	})
	void conflictsExcludeOnlyOverlapsAndTakePriorityOverNotice(String start, String end, String expected) {
		var booking = new CalendarRules.Interval(Instant.parse("2027-03-05T09:00:00Z"),
				Instant.parse("2027-03-05T10:00:00Z"));
		var slot = new CalendarRules.Interval(Instant.parse("2027-03-05T" + start + ":00Z"),
				Instant.parse("2027-03-05T" + end + ":00Z"));
		var now = Instant.parse(expected.equals("BUSY") ? "2027-03-05T08:44:59Z" : "2027-03-05T07:00:00Z");
		assertThat(CalendarRules.status(now, slot, List.of(booking)).name()).isEqualTo(expected);
	}
}
