package com.motothon.applicationledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 差戻しのコンストラクターは、不正な理由ではオブジェクトを作らない。
 * 遷移の表は HTTP の StatusChangeApiTest でも確かめる。
 */
class StatusChangeTest {

	@ParameterizedTest
	@MethodSource("rejectedReasons")
	void rejectsReasonBeforeTheObjectExists(String reason, String message) {
		assertThatThrownBy(() -> new SendBack(reason))
				.isInstanceOfSatisfying(InvalidInputException.class, ex -> assertThat(ex.getErrors())
						.singleElement()
						.satisfies(error -> {
							assertThat(error.field()).isEqualTo("reason");
							assertThat(error.message()).isEqualTo(message);
						}));
	}

	@ParameterizedTest
	@CsvSource({ "a", "あ" })
	void acceptsReasonAtShortLengths(String reason) {
		SendBack sendBack = new SendBack(reason);
		assertThat(sendBack.reason()).isEqualTo(reason);
		assertThat(sendBack.toStatus()).isEqualTo(ApplicationStatus.RETURNED);
	}

	@Test
	void keepsSurroundingSpacesInReason() {
		SendBack sendBack = new SendBack(" 理由 ");
		assertThat(sendBack.reason()).isEqualTo(" 理由 ");
	}

	@Test
	void acceptsReasonAtExactMaxLength() {
		String reason = "あ".repeat(SendBack.REASON_MAX);
		SendBack sendBack = new SendBack(reason);
		assertThat(sendBack.reason()).isEqualTo(reason);
		assertThat(sendBack.reason()).hasSize(SendBack.REASON_MAX);
	}

	@ParameterizedTest(name = "{1} -> {0} allowed={2}")
	@CsvSource({
			"IN_REVIEW,RECEIVED,true",
			"APPROVED,IN_REVIEW,true",
			"RETURNED,IN_REVIEW,true",
			"RECEIVED,RETURNED,true",
			"RECEIVED,RECEIVED,false",
			"IN_REVIEW,IN_REVIEW,false",
			"APPROVED,APPROVED,false",
			"RETURNED,RETURNED,false",
			"APPROVED,RECEIVED,false",
			"RETURNED,RECEIVED,false",
			"RECEIVED,IN_REVIEW,false",
			"IN_REVIEW,APPROVED,false",
			"APPROVED,RETURNED,false",
			"RETURNED,APPROVED,false",
			"IN_REVIEW,RETURNED,false",
			"RECEIVED,APPROVED,false"
	})
	void allowsOnlyTheFourTransitions(String to, String from, boolean allowed) {
		StatusChange change = StatusChange.of(ApplicationStatus.valueOf(to), "理由");
		assertThat(change.isAllowedFrom(ApplicationStatus.valueOf(from))).isEqualTo(allowed);
		if (ApplicationStatus.RETURNED.name().equals(to)) {
			assertThat(change.reason()).isEqualTo("理由");
		}
		else {
			assertThat(change.reason()).isNull();
		}
	}

	private static Stream<Arguments> rejectedReasons() {
		return Stream.of(
				Arguments.of(null, "必須です"),
				Arguments.of("", "必須です"),
				Arguments.of(" ", "空白のみは指定できません"),
				Arguments.of("\t", "空白のみは指定できません"),
				Arguments.of("\n", "空白のみは指定できません"),
				Arguments.of("\r\n", "空白のみは指定できません"),
				Arguments.of("\u3000", "空白のみは指定できません"),
				Arguments.of(" \t\n\u3000 ", "空白のみは指定できません"),
				Arguments.of("a".repeat(SendBack.REASON_MAX + 1), "500文字以内で指定してください"));
	}

}
