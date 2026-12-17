package com.motothon.applicationledger.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class OperatorNameFilterTest {

	@Test
	void decodesUtf8HeaderThatTomcatReadAsLatin1() {
		String original = "検証担当";
		String asTomcat = new String(original.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
		assertThat(OperatorNameFilter.decodeUtf8(asTomcat)).isEqualTo(original);
	}

	@Test
	void leavesAsciiHeaderUnchanged() {
		assertThat(OperatorNameFilter.decodeUtf8("yamada")).isEqualTo("yamada");
		assertThat(OperatorNameFilter.decodeUtf8("  yamada  ")).isEqualTo("  yamada  ");
	}

}
