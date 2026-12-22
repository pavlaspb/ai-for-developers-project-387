package io.github.pavlaspb.calendar;

import java.util.UUID;

import io.github.pavlaspb.calendar.model.MeetingType;
import static io.github.pavlaspb.calendar.model.MeetingType.DurationMinutesEnum.NUMBER_30;
import static io.github.pavlaspb.calendar.model.MeetingType.DurationMinutesEnum.NUMBER_60;

final class CatalogFixtures {
	static final String INTRO = "07a53ea6-17ce-4d19-8fd0-941ff195a9b2";
	static final String REVIEW = "17d7eb37-b142-475b-a925-3d59c9a9ebdc";

	static void populate(CalendarStore calendar) {
		calendar.addMeetingType(new MeetingType(UUID.fromString(REVIEW),
				"Разбор", "Обсудим проект и наметим следующие шаги.", NUMBER_60));
		calendar.addMeetingType(new MeetingType(UUID.fromString(INTRO),
				"Знакомство", "Вводный звонок", NUMBER_30));
	}
}
