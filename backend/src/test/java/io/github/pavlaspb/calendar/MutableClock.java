package io.github.pavlaspb.calendar;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

final class MutableClock extends Clock {
	private volatile Instant now;

	MutableClock(String timestamp) {
		set(timestamp);
	}

	void set(String timestamp) {
		now = Instant.parse(timestamp);
	}

	@Override
	public ZoneId getZone() {
		return ZoneOffset.UTC;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return Clock.fixed(now, zone);
	}

	@Override
	public Instant instant() {
		return now;
	}
}
