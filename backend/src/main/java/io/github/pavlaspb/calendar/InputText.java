package io.github.pavlaspb.calendar;

import java.util.UUID;

final class InputText {
	static UUID uuid(String value) {
		var id = UUID.fromString(value);
		if (!id.toString().equalsIgnoreCase(value)) {
			throw new IllegalArgumentException("Некорректный UUID");
		}
		return id;
	}

	static String trim(String value) {
		return value == null ? "" : value.replaceAll("(?U)^\\s+|(?<!\\s)\\s+$", "");
	}
}
