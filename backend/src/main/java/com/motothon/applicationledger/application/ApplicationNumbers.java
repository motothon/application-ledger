package com.motothon.applicationledger.application;

/**
 * 申請番号は A- と 6 桁以上の連番（例: A-000001）。
 * 6 桁未満だけゼロ埋めし、1000000 以降は桁を削らない。
 */
public final class ApplicationNumbers {

	static final int MIN_WIDTH = 6;

	private ApplicationNumbers() {
	}

	public static String format(long sequence) {
		if (sequence <= 0) {
			throw new IllegalArgumentException("sequence must be positive");
		}
		String digits = Long.toString(sequence);
		if (digits.length() < MIN_WIDTH) {
			digits = "0".repeat(MIN_WIDTH - digits.length()) + digits;
		}
		return "A-" + digits;
	}

}
