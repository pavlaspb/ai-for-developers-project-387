package io.github.pavlaspb.calendar;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static io.github.pavlaspb.calendar.CatalogFixtures.INTRO;
import static io.github.pavlaspb.calendar.CatalogFixtures.REVIEW;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BookingApiTest {
	private static final String AT_TEN = "2027-03-05T10:00:00+01:00";

	@Autowired RestTestClient client;
	@Autowired JsonMapper json;
	@TestBean Clock clock;

	static MutableClock clock() {
		return new MutableClock("2027-03-05T07:00:00Z");
	}

	@BeforeEach
	void populate(@Autowired CalendarStore calendar) {
		CatalogFixtures.populate(calendar);
	}

	@Test
	void listsUnfinishedCallsOfAllTypesInOrderWithoutContacts() {
		assertThat(schedule().path("bookings").size()).isZero();
		var intro = post(client, UUID.randomUUID().toString(), request(INTRO, "2027-03-05T11:00:00+01:00")).created();
		var review = post(client, UUID.randomUUID().toString(),
				request(REVIEW, AT_TEN).replace("}", ",\"comment\":\"Вопрос\"}")).created();
		((MutableClock) clock).set("2027-03-05T09:59:59.999Z");
		var result = schedule();
		assertThat(result.path("ownerTimeZone").asString()).isEqualTo("Europe/Belgrade");
		assertThat(result.path("serverNow").asString()).isEqualTo("2027-03-05T10:59:59.999+01:00");
		assertThat(result.path("bookings").valueStream()).containsExactly(
				((ObjectNode) review).put("guestName", "Лиса"),
				((ObjectNode) intro).put("guestName", "Лиса"));
		((MutableClock) clock).set("2027-03-05T10:00:00Z");
		assertThat(bookingIds()).containsExactly(intro.path("id"));
	}

	private List<JsonNode> bookingIds() {
		return schedule().path("bookings").valueStream().map(row -> row.path("id")).toList();
	}

	private JsonNode schedule() {
		var result = client.get().uri("/api/bookings").exchange().expectStatus().isOk()
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		return json.readTree(result.getResponseBody());
	}

	@Test
	void showsContactsOnlyUntilEndOfCall() {
		var review = post(client, UUID.randomUUID().toString(),
				request(REVIEW, AT_TEN).replace("}", ",\"comment\":\" Вопрос \"}")).created();
		var intro = post(client, UUID.randomUUID().toString(), request(INTRO, "2027-03-05T11:00:00+01:00")).created();
		var id = review.path("id").asString();
		((MutableClock) clock).set("2027-03-05T09:30:00Z");
		assertThat(details(id, 200)).isEqualTo(((ObjectNode) review)
				.put("guestName", "Лиса").put("guestEmail", "fox@example.org").put("comment", "Вопрос"));
		assertThat(details(intro.path("id").asString(), 200).has("comment")).isFalse();
		((MutableClock) clock).set("2027-03-05T10:00:00Z");
		assertThat(details(id, 404).path("code").asString()).isEqualTo("BOOKING_NOT_FOUND");
		assertThat(details(UUID.randomUUID().toString(), 404).path("code").asString()).isEqualTo("BOOKING_NOT_FOUND");
		assertThat(details("bad", 400).path("code").asString()).isEqualTo("VALIDATION_ERROR");
	}

	private JsonNode details(String id, int status) {
		var result = client.get().uri("/api/bookings/" + id).exchange().expectStatus().isEqualTo(status)
				.expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		return json.readTree(result.getResponseBody());
	}

	@Test
	void confirmsCalculatedIntervalAndMarksOnlyOverlappingSlotsBusy() {
		var booking = post(client, UUID.randomUUID().toString(), request(REVIEW, AT_TEN)).created();
		assertThat(booking.size()).isEqualTo(5);
		assertThat(booking.path("meetingTypeId").asString()).isEqualTo(REVIEW);
		assertThat(booking.path("title").asString()).isEqualTo("Разбор");
		assertThat(booking.path("start").asString()).isEqualTo(AT_TEN);
		assertThat(booking.path("end").asString()).isEqualTo("2027-03-05T11:00:00+01:00");
		var slots = slots();
		assertThat(slots.get(2).path("start").asString()).isEqualTo("2027-03-05T09:30:00+01:00");
		assertThat(slots.get(2).path("status").asString()).isEqualTo("AVAILABLE");
		for (int i = 3; i <= 7; i++) {
			assertThat(slots.get(i).path("status").asString()).isEqualTo("BUSY");
		}
		assertThat(slots.get(8).path("status").asString()).isEqualTo("AVAILABLE");
	}

	@ParameterizedTest
	@CsvSource({"10:30,true", "10:45,true", "10:30,false", "10:45,false"})
	void rejectsOverlapInEitherOrder(String time, boolean reviewFirst) {
		var review = request(REVIEW, AT_TEN);
		var intro = request(INTRO, "2027-03-05T" + time + ":00+01:00");
		var winner = post(client, UUID.randomUUID().toString(), reviewFirst ? review : intro).created();
		var before = slots();
		var loser = post(client, UUID.randomUUID().toString(), reviewFirst ? intro : review);
		assertThat(loser.status()).isEqualTo(409);
		assertThat(loser.body().path("code").asString()).isEqualTo("SLOT_BUSY");
		assertThat(slots()).isEqualTo(before);
		assertThat(bookingIds()).containsExactly(winner.path("id"));
	}

	@Test
	void allowsBackToBackBookings() {
		var review = post(client, UUID.randomUUID().toString(), request(REVIEW, AT_TEN)).created();
		var intro = post(client, UUID.randomUUID().toString(), request(INTRO, "2027-03-05T11:00:00+01:00")).created();
		assertThat(intro.path("id")).isNotEqualTo(review.path("id"));
		assertThat(intro.path("start")).isEqualTo(review.path("end"));
		assertThat(intro.path("end").asString()).isEqualTo("2027-03-05T11:30:00+01:00");
		assertThat(busyCount()).isEqualTo(7);
		assertThat(bookingIds()).containsExactly(review.path("id"), intro.path("id"));
	}

	private long busyCount() {
		return slots().valueStream().filter(slot -> "BUSY".equals(slot.path("status").asString())).count();
	}

	@ParameterizedTest
	@CsvSource({"10:30,409", "10:45,409", "11:00,201"})
	void concurrentRequestsRespectEveryMeetingType(String time, int expectedSecondStatus) throws Exception {
		assertThat(busyCount()).isZero();
		var gate = new CyclicBarrier(2);
		try (var workers = Executors.newFixedThreadPool(2)) {
			var first = workers.submit(() -> race(gate, request(REVIEW, AT_TEN)));
			var second = workers.submit(() -> race(gate, request(INTRO, "2027-03-05T" + time + ":00+01:00")));
			var a = first.get(10, SECONDS);
			var b = second.get(10, SECONDS);
			assertThat(new int[]{a.status(), b.status()}).containsExactlyInAnyOrder(201, expectedSecondStatus);
			if (expectedSecondStatus == 201) {
				assertThat(a.created().path("id")).isNotEqualTo(b.created().path("id"));
				assertThat(bookingIds()).containsExactly(a.created().path("id"), b.created().path("id"));
				assertThat(busyCount()).isEqualTo(7);
			} else {
				var loser = a.status() == 409 ? a : b;
				var winner = a.status() == 201 ? a : b;
				assertThat(bookingIds()).containsExactly(winner.created().path("id"));
				assertThat(loser.body().path("code").asString()).isEqualTo("SLOT_BUSY");
				assertThat(busyCount()).isEqualTo(winner.created().path("meetingTypeId").asString().equals(REVIEW) ? 5 : 3);
			}
		}
	}

	private Reply race(CyclicBarrier gate, String body) throws Exception {
		var independent = client.mutate().build();
		var key = UUID.randomUUID().toString();
		gate.await(5, SECONDS);
		return post(independent, key, body);
	}

	@ParameterizedTest
	@CsvSource({"guestEmail,fox@!.org", "meetingTypeId,B6U+phfOTRmP0JQf8ZWpsg=="})
	void rejectsMalformedFieldsBeforeBooking(String field, String value) {
		var body = (ObjectNode) json.readTree(request(INTRO, AT_TEN));
		invalid(UUID.randomUUID().toString(), body.put(field, value).toString(), field);
	}

	@Test
	void rejectsInvalidGuestDataAndMalformedRequestsWithoutReservingKey() {
		var key = UUID.randomUUID().toString();
		var valid = request(REVIEW, AT_TEN);
		invalid(null, valid, "Idempotency-Key");
		invalid("1-2-3-4-5", valid, "Idempotency-Key");
		invalid(key, "{}", "meetingTypeId", "start", "guestName", "guestEmail");
		invalid(key, valid.replace(REVIEW, "bad"), "meetingTypeId");
		invalid(key, valid.replace(AT_TEN, "2027-03-05T10:00:00"), "start");
		invalid(key, valid.replace("\"" + AT_TEN + "\"", "1804237200"), "start");
		invalid(key, valid.replace("Лиса", " "), "guestName");
		invalid(key, valid.replace("Лиса", "я".repeat(101)), "guestName");
		invalid(key, valid.replace("fox@example.org", "fox@"), "guestEmail");
		invalid(key, valid.replace("fox@example.org", "a".repeat(243) + "@example.org"), "guestEmail");
		invalid(key, valid.replace("}", ",\"comment\":\"" + "я".repeat(501) + "\"}"), "comment");
		post(client, key, valid.replace("Лиса", "я".repeat(100))).created();
	}

	private void invalid(String key, String body, String... fields) {
		var response = post(client, key, body);
		assertThat(response.status()).isEqualTo(400);
		assertThat(response.body().path("code").asString()).isEqualTo("VALIDATION_ERROR");
		for (String field : fields) {
			assertThat(response.body().path("fields").path(field).asString("")).isNotBlank();
		}
		assertThat(busyCount()).isZero();
		assertThat(bookingIds()).isEmpty();
	}

	@Test
	void enforcesBelgradeWindowWorkingHoursGridAndNoticeWithoutChangingSlots() {
		var key = UUID.randomUUID().toString();
		refuse(key, request(UUID.randomUUID().toString(), AT_TEN), 404, "MEETING_TYPE_NOT_FOUND");
		refuse(key, request(REVIEW, "2027-03-19T10:00:00+01:00"), 400, "OUTSIDE_WINDOW");
		refuse(key, request(REVIEW, "2027-03-06T10:00:00+01:00"), 400, "OUTSIDE_WORKING_HOURS");
		refuse(key, request(REVIEW, "2027-03-05T17:15:00+01:00"), 400, "OUTSIDE_WORKING_HOURS");
		refuse(key, request(REVIEW, "2027-03-05T10:07:00+01:00"), 400, "OFF_GRID");
		refuse(key, request(REVIEW, "2027-03-05T10:00:00.001+01:00"), 400, "OFF_GRID");
		post(client, key, request(REVIEW, AT_TEN)).created();
		((MutableClock) clock).set("2027-03-05T08:00:30Z");
		var another = UUID.randomUUID().toString();
		refuse(another, request(INTRO, "2027-03-05T09:00:00+01:00"), 409, "SLOT_STARTED");
		refuse(another, request(INTRO, "2027-03-05T09:30:00+01:00"), 409, "TOO_SOON");
		refuse(another, request(INTRO, AT_TEN), 409, "SLOT_BUSY");
	}

	private void refuse(String key, String body, int status, String code) {
		var before = slots();
		var ids = bookingIds();
		var response = post(client, key, body);
		assertThat(response.status()).as("%s", response.body()).isEqualTo(status);
		assertThat(response.body().path("code").asString()).isEqualTo(code);
		assertThat(response.body().path("message").asString()).isNotBlank();
		assertThat(slots()).isEqualTo(before);
		assertThat(bookingIds()).isEqualTo(ids);
	}

	@Test
	void onlySuccessfulAttemptsRetainKeyUntilEndOfCall() {
		var key = UUID.randomUUID().toString();
		var original = request(REVIEW, AT_TEN);
		var confirmation = post(client, key, original).created();
		var equivalent = original.replace(AT_TEN, "2027-03-05T09:00:00Z")
				.replace(" Лиса ", "Лиса").replace("}", ",\"comment\":\" \"}");
		assertThat(post(client, key, equivalent).created()).isEqualTo(confirmation);
		refuse(key, original.replace("Лиса", "Волк"), 409, "IDEMPOTENCY_KEY_REUSED");
		((MutableClock) clock).set("2027-03-05T09:30:00Z");
		assertThat(post(client, key, original).created()).isEqualTo(confirmation);
		((MutableClock) clock).set("2027-03-05T10:00:00Z");
		refuse(key, original, 409, "SLOT_STARTED");
		post(client, key, request(INTRO, "2027-03-05T12:00:00+01:00")).created();
	}

	private JsonNode slots() {
		var result = client.get().uri("/api/meeting-types/" + INTRO + "/slots").exchange().expectStatus().isOk()
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		return json.readTree(result.getResponseBody()).path("slots");
	}

	private String request(String type, String start) {
		return """
				{"meetingTypeId":"%s","start":"%s","guestName":" Лиса ","guestEmail":" fox@example.org "}
				""".formatted(type, start);
	}

	private Reply post(RestTestClient http, String key, String body) {
		var call = http.post().uri("/api/bookings").contentType(MediaType.APPLICATION_JSON);
		if (key != null) {
			call.header("Idempotency-Key", key);
		}
		var result = call.body(body).exchange().expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		return new Reply(result.getStatus().value(), json.readTree(result.getResponseBody()));
	}

	private record Reply(int status, JsonNode body) {
		JsonNode created() {
			assertThat(status).as("POST /api/bookings → %s", body).isEqualTo(201);
			assertThat(UUID.fromString(body.path("id").asString())).isNotNull();
			return body;
		}
	}
}
