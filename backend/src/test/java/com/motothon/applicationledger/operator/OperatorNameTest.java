package com.motothon.applicationledger.operator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OperatorNameTest {

	@Test
	void rejectsMissingAndEmpty() {
		assertThat(OperatorName.normalize(null)).isEmpty();
		assertThat(OperatorName.normalize("")).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = { " ", "   ", "\t", "\n", "\u3000", " \u3000 " })
	void rejectsWhitespaceOnly(String raw) {
		assertThat(OperatorName.normalize(raw)).isEmpty();
	}

	@Test
	void acceptsOneCharacter() {
		assertThat(OperatorName.normalize("a")).contains("a");
	}

	@Test
	void acceptsExactlyMaxLength() {
		String name = "あ".repeat(100);
		assertThat(OperatorName.normalize(name)).contains(name);
	}

	@Test
	void rejectsOneOverMaxLength() {
		assertThat(OperatorName.normalize("あ".repeat(101))).isEmpty();
	}

	@Test
	void stripsSurroundingWhitespaceBeforeCountingLength() {
		String name = "a".repeat(100);
		assertThat(OperatorName.normalize(" \u3000" + name + "\u3000 ")).contains(name);
		assertThat(OperatorName.normalize(" " + "a".repeat(101) + " ")).isEmpty();
	}

	@Test
	void keepsInnerWhitespace() {
		assertThat(OperatorName.normalize("  申請 一郎  ")).contains("申請 一郎");
	}

}
