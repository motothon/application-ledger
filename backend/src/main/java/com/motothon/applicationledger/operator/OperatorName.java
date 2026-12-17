package com.motothon.applicationledger.operator;

import java.util.Optional;

/**
 * 操作者名の規則。トークンの name を前後の空白を除いて1文字以上100文字以内に限る。
 */
public final class OperatorName {

	public static final int MAX_LENGTH = 100;

	private OperatorName() {
	}

	/** 規則に合えば前後の空白を除いた名前、合わなければ空。 */
	public static Optional<String> normalize(String raw) {
		if (raw == null) {
			return Optional.empty();
		}
		String name = raw.strip();
		if (name.isEmpty() || name.length() > MAX_LENGTH) {
			return Optional.empty();
		}
		return Optional.of(name);
	}

}
