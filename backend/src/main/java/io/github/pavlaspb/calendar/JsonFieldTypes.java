package io.github.pavlaspb.calendar;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.stereotype.Component;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

@Component
class JsonFieldTypes implements JsonMapperBuilderCustomizer {
	@Override
	public void customize(JsonMapper.Builder builder) {
		builder.withCoercionConfig(String.class, config -> config
				.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
				.setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
				.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
		builder.withCoercionConfig(BigDecimal.class, config -> config
				.setCoercion(CoercionInputShape.String, CoercionAction.Fail));
		builder.addModule(new SimpleModule()
				.addDeserializer(UUID.class, new UuidText())
				.addDeserializer(OffsetDateTime.class, new OffsetTimestamp()));
	}

	// Стандартный десериализатор Jackson принимает также UUID в Base64.
	private static class UuidText extends ValueDeserializer<UUID> {
		@Override
		public UUID deserialize(JsonParser parser, DeserializationContext context) {
			try {
				return InputText.uuid(parser.getString());
			} catch (IllegalArgumentException error) {
				return context.reportInputMismatch(UUID.class, "Укажите UUID.");
			}
		}
	}

	// Jackson по умолчанию также принимает число секунд без смещения.
	private static class OffsetTimestamp extends ValueDeserializer<OffsetDateTime> {
		@Override
		public OffsetDateTime deserialize(JsonParser parser, DeserializationContext context) {
			try {
				return OffsetDateTime.parse(parser.getString());
			} catch (DateTimeParseException error) {
				return context.reportInputMismatch(OffsetDateTime.class, "Укажите время со смещением.");
			}
		}
	}
}
