package io.github.pavlaspb.calendar;

import java.nio.file.Path;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.model.Request;
import com.atlassian.oai.validator.model.SimpleResponse;
import org.springframework.test.web.servlet.client.EntityExchangeResult;

import static org.assertj.core.api.Assertions.assertThat;

final class OpenApiContract {
	private static final OpenApiInteractionValidator VALIDATOR = OpenApiInteractionValidator
			.createForSpecificationUrl(Path.of("../contract/openapi.yaml").toUri().toString()).build();

	static void assertResponse(EntityExchangeResult<byte[]> result) {
		var response = SimpleResponse.Builder.status(result.getStatus().value())
				.withContentType(result.getResponseHeaders().getFirst("Content-Type"))
				.withBody(result.getResponseBody()).build();
		var report = VALIDATOR.validateResponse(result.getUrl().getPath(),
				Request.Method.valueOf(result.getMethod().name()), response);
		assertThat(report.hasErrors()).as("%s", report.getMessages()).isFalse();
	}
}
