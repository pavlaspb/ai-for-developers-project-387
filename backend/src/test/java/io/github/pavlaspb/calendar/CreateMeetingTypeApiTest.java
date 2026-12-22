package io.github.pavlaspb.calendar;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;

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
class CreateMeetingTypeApiTest {
	private static final String PATH = "/api/meeting-types";
	private static final String INTRO = """
			{"title":"  Знакомство ", "description":" Вводный звонок  ", "durationMinutes":30}
			""";

	@Autowired
	RestTestClient client;

	@Test
	void publishesTrimmedMeetingTypeWithServerId() {
		var created = client.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(INTRO).exchange()
				.expectStatus().isCreated()
				.expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.id").value(id -> UUID.fromString((String) id))
				.jsonPath("$.title").isEqualTo("Знакомство")
				.jsonPath("$.description").isEqualTo("Вводный звонок")
				.jsonPath("$.durationMinutes").isEqualTo(30)
				.returnResult().getResponseBodyContent();
		client.get().uri(PATH).exchange().expectStatus().isOk()
				.expectBody().consumeWith(OpenApiContract::assertResponse)
				.json("[" + new String(created, StandardCharsets.UTF_8) + "]", JsonCompareMode.STRICT);
	}

	@Test
	void rejectsInvalidFieldsWithoutPublishing() {
		reject("{}", "title", "description", "durationMinutes");
		reject(INTRO.replace("Знакомство", "  "), "title");
		reject(INTRO.replace("Вводный звонок", "  "), "description");
		reject(INTRO.replace("Знакомство", "я".repeat(101)), "title");
		reject(INTRO.replace("Вводный звонок", "я".repeat(501)), "description");
		reject(INTRO.replace("\"  Знакомство \"", "42"), "title");
		reject(INTRO.replace("\" Вводный звонок  \"", "true"), "description");
		for (var value : new String[]{"null", "31", "30.5", "\"30\"", "true", "[]"}) {
			reject(INTRO.replace("30", value), "durationMinutes");
		}
	}

	private void reject(String request, String... fields) {
		var body = client.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(request).exchange()
				.expectStatus().isBadRequest()
				.expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.code").isEqualTo("VALIDATION_ERROR");
		for (String field : fields) {
			body.jsonPath("$.fields." + field).isNotEmpty();
		}
		client.get().uri(PATH).exchange().expectStatus().isOk()
				.expectBody().consumeWith(OpenApiContract::assertResponse).json("[]", JsonCompareMode.STRICT);
	}

	@Test
	void admitsOnlyOneConcurrentCreationPerTitleAndDuration() throws Exception {
		var start = new CyclicBarrier(2);
		var other = INTRO.replace("Знакомство", "знакомство").replace("Вводный звонок", "Встреча");
		Callable<Integer> create = () -> {
			var independent = client.mutate().build();
			start.await(5, SECONDS);
			return independent.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(INTRO).exchange()
					.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult().getStatus().value();
		};
		try (var workers = Executors.newFixedThreadPool(2)) {
			var a = workers.submit(create);
			var b = workers.submit(create);
			assertThat(new int[]{a.get(10, SECONDS), b.get(10, SECONDS)}).containsExactlyInAnyOrder(201, 409);
		}
		client.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(other).exchange()
				.expectStatus().isEqualTo(409).expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.code").isEqualTo("MEETING_TYPE_ALREADY_EXISTS")
				.jsonPath("$.fields.title").isNotEmpty();
		client.get().uri(PATH).exchange().expectStatus().isOk().expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.length()").isEqualTo(1).jsonPath("$[0].description").isEqualTo("Вводный звонок");

		client.post().uri(PATH).contentType(MediaType.APPLICATION_JSON).body(other.replace("30", "60")).exchange()
				.expectStatus().isCreated().expectBody().consumeWith(OpenApiContract::assertResponse);
		client.get().uri(PATH).exchange().expectStatus().isOk().expectBody().consumeWith(OpenApiContract::assertResponse)
				.jsonPath("$.length()").isEqualTo(2)
				.jsonPath("$[0].durationMinutes").isEqualTo(30)
				.jsonPath("$[1].durationMinutes").isEqualTo(60)
				.jsonPath("$[*].id").value(ids -> assertThat((java.util.List<?>) ids).doesNotHaveDuplicates());
	}
}
