package com.motothon.applicationledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ApplicationNumbersTest {

	@Test
	void formatsAtLeastSixDigits() {
		assertThat(ApplicationNumbers.format(1)).isEqualTo("A-000001");
		assertThat(ApplicationNumbers.format(999_999)).isEqualTo("A-999999");
	}

	@Test
	void doesNotTruncateWhenSequenceGrowsPastSixDigits() {
		assertThat(ApplicationNumbers.format(1_000_000)).isEqualTo("A-1000000");
		assertThat(ApplicationNumbers.format(1_000_000)).matches("^A-[0-9]{6,}$");
	}

	@Test
	void rejectsNonPositiveSequence() {
		assertThatThrownBy(() -> ApplicationNumbers.format(0))
				.isInstanceOf(IllegalArgumentException.class);
	}

}
