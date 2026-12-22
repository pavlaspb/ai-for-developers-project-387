package io.github.pavlaspb.calendar;

import java.time.Clock;

import org.springframework.test.context.bean.override.convention.TestBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GuestCalendarApiTest {
	@TestBean
	Clock clock;

	static Clock clock() {
		return new MutableClock("2027-03-05T08:00:29Z");
	}

	private static final String TYPE = "/api/meeting-types/" + CatalogFixtures.INTRO;

	@Test
	void opensMeetingTypeById(@Autowired RestTestClient client, @Autowired CalendarStore calendar) {
		CatalogFixtures.populate(calendar);
		client.get().uri(TYPE).exchange().expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse)
				.json("""
						{"id":"%s","title":"Знакомство",
						 "description":"Вводный звонок","durationMinutes":30}
						""".formatted(CatalogFixtures.INTRO), JsonCompareMode.STRICT);
	}

	@Test
	void explainsInvalidAndExpiredLinks(@Autowired RestTestClient client) {
		for (var suffix : new String[]{"", "/slots"}) {
			client.get().uri(TYPE + suffix).exchange().expectStatus().isNotFound()
					.expectHeader().contentType(MediaType.APPLICATION_JSON)
					.expectBody().consumeWith(OpenApiContract::assertResponse)
					.jsonPath("$.code").isEqualTo("MEETING_TYPE_NOT_FOUND")
					.jsonPath("$.message").isNotEmpty();
			client.get().uri("/api/meeting-types/invalid" + suffix).exchange().expectStatus().isBadRequest()
					.expectHeader().contentType(MediaType.APPLICATION_JSON)
					.expectBody().consumeWith(OpenApiContract::assertResponse)
					.jsonPath("$.code").isEqualTo("VALIDATION_ERROR")
					.jsonPath("$.fields.id").isNotEmpty();
		}
	}

	@Test
	void showsEveryFutureIntervalWithoutBookingDetails(@Autowired RestTestClient client,
			@Autowired CalendarStore calendar) {
		CatalogFixtures.populate(calendar);
		client.post().uri("/api/bookings").contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", "2277cd59-5ee0-4e4f-9f5d-311cdf4af06b").body("""
						{"meetingTypeId":"%s","start":"2027-03-05T09:00:00Z",
						 "guestName":"Лиса","guestEmail":"fox@example.org"}
						""".formatted(CatalogFixtures.REVIEW)).exchange().expectStatus().isCreated();
		((MutableClock) clock).set("2027-03-05T08:00:30Z");
		client.get().uri(TYPE + "/slots").exchange().expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.ownerTimeZone").isEqualTo("Europe/Belgrade")
				.jsonPath("$.windowStart").isEqualTo("2027-03-05T00:00:00+01:00")
				.jsonPath("$.windowEnd").isEqualTo("2027-03-19T00:00:00+01:00")
				.jsonPath("$.slots.length()").isEqualTo(349)
				.jsonPath("$.slots[0].start").isEqualTo("2027-03-05T09:15:00+01:00")
				.jsonPath("$.slots[1].status").isEqualTo("TOO_SOON")
				.jsonPath("$.slots[2].status").isEqualTo("BUSY")
				.jsonPath("$.slots[3].length()").isEqualTo(3)
				.jsonPath("$.slots[3].start").isEqualTo("2027-03-05T10:00:00+01:00")
				.jsonPath("$.slots[3].end").isEqualTo("2027-03-05T10:30:00+01:00")
				.jsonPath("$.slots[3].status").isEqualTo("BUSY")
				.jsonPath("$.slots[6].status").isEqualTo("BUSY")
				.jsonPath("$.slots[7].status").isEqualTo("AVAILABLE")
				.jsonPath("$.slots[348].start").isEqualTo("2027-03-18T17:30:00+01:00");
	}
}
