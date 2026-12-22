package io.github.pavlaspb.calendar;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class BookingRetryApiTest {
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

	@ParameterizedTest
	@ValueSource(strings = {"Лиса", "Волк"})
	void concurrentRequestsWithOneKeyRetainExactlyOneConfirmation(String otherGuest) throws Exception {
		var gate = new CyclicBarrier(2);
		var key = UUID.randomUUID().toString();
		try (var workers = Executors.newFixedThreadPool(2)) {
			var first = workers.submit(() -> race(gate, key, "Лиса"));
			var second = workers.submit(() -> race(gate, key, otherGuest));
			var a = first.get(10, SECONDS);
			var b = second.get(10, SECONDS);
			boolean firstWon = a.getStatus().value() == 201;
			var winner = firstWon ? a : b;
			var other = firstWon ? b : a;
			var guest = firstWon ? "Лиса" : otherGuest;
			assertThat(winner.getStatus().value()).isEqualTo(201);
			if (otherGuest.equals("Лиса")) {
				assertThat(other.getStatus().value()).isEqualTo(201);
				assertThat(other.getResponseBody()).isEqualTo(winner.getResponseBody());
			} else {
				assertThat(other.getStatus().value()).isEqualTo(409);
				assertThat(json.readTree(other.getResponseBody()).path("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
			}
			var id = json.readTree(winner.getResponseBody()).path("id").asString();
			client.get().uri("/api/bookings").exchange().expectStatus().isOk()
					.expectBody().consumeWith(OpenApiContract::assertResponse)
					.jsonPath("$.bookings.length()").isEqualTo(1)
					.jsonPath("$.bookings[0].id").isEqualTo(id)
					.jsonPath("$.bookings[0].guestName").isEqualTo(guest);
		}
	}

	private EntityExchangeResult<byte[]> race(CyclicBarrier gate, String key, String guest) throws Exception {
		var http = client.mutate().build();
		var body = """
				{"meetingTypeId":"%s","start":"2027-03-05T10:00:00+01:00",
				 "guestName":"%s","guestEmail":"guest@example.org"}
				""".formatted(CatalogFixtures.INTRO, guest);
		gate.await(5, SECONDS);
		return http.post().uri("/api/bookings").contentType(MediaType.APPLICATION_JSON)
				.header("Idempotency-Key", key).body(body).exchange().expectHeader().contentType(MediaType.APPLICATION_JSON)
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
	}
}
