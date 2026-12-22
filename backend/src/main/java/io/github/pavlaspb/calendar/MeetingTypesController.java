package io.github.pavlaspb.calendar;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.pavlaspb.calendar.api.MeetingTypesApi;
import io.github.pavlaspb.calendar.model.MeetingType;
import io.github.pavlaspb.calendar.model.MeetingTypeAlreadyExists;
import io.github.pavlaspb.calendar.model.NewMeetingType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestController;

@RestController
record MeetingTypesController(CalendarStore calendar) implements MeetingTypesApi {

	@Override
	public ResponseEntity<List<MeetingType>> listMeetingTypes() {
		return ResponseEntity.ok(calendar.meetingTypes());
	}

	@Override
	public ResponseEntity<MeetingType> createMeetingType(NewMeetingType request) {
		var title = InputText.trim(request.title());
		var description = InputText.trim(request.description());
		var fields = new HashMap<String, String>();
		if (title.isEmpty() || title.codePointCount(0, title.length()) > 100) {
			fields.put("title", "Введите название от 1 до 100 символов.");
		}
		if (description.isEmpty() || description.codePointCount(0, description.length()) > 500) {
			fields.put("description", "Введите описание от 1 до 500 символов.");
		}
		if (request.durationMinutes() == null) {
			fields.put("durationMinutes", "Выберите 15, 30, 45 или 60 минут.");
		}
		if (!fields.isEmpty()) {
			throw new InvalidFieldsException(fields);
		}
		var type = calendar.createMeetingType(title, description,
				MeetingType.DurationMinutesEnum.fromValue(request.durationMinutes().getValue()));
		return ResponseEntity.status(HttpStatus.CREATED).body(type);
	}

	@ExceptionHandler(CalendarStore.DuplicateMeetingTypeException.class)
	ResponseEntity<MeetingTypeAlreadyExists> duplicate() {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new MeetingTypeAlreadyExists(
				MeetingTypeAlreadyExists.CodeEnum.MEETING_TYPE_ALREADY_EXISTS,
				Map.of("title", "Тип встречи с таким названием и длительностью уже есть.")));
	}
}
