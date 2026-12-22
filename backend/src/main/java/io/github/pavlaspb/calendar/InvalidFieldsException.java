package io.github.pavlaspb.calendar;

import java.util.Map;

class InvalidFieldsException extends RuntimeException {
	final Map<String, String> fields;

	InvalidFieldsException(Map<String, String> fields) {
		this.fields = fields;
	}
}
