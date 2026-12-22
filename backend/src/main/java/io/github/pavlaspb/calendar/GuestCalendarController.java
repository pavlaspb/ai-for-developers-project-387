package io.github.pavlaspb.calendar;

import java.util.UUID;

import io.github.pavlaspb.calendar.api.GuestCalendarApi;
import io.github.pavlaspb.calendar.model.BookingWindow;
import io.github.pavlaspb.calendar.model.MeetingType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
record GuestCalendarController(CalendarStore calendar) implements GuestCalendarApi {
	@Override
	public ResponseEntity<MeetingType> getMeetingType(UUID id) {
		return ResponseEntity.ok(calendar.meetingType(id).orElseThrow(CalendarStore.UnknownType::new));
	}

	@Override
	public ResponseEntity<BookingWindow> listSlots(UUID id) {
		return ResponseEntity.ok(calendar.slots(id).orElseThrow(CalendarStore.UnknownType::new));
	}
}
