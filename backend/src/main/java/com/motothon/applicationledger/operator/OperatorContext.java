package com.motothon.applicationledger.operator;

/**
 * 今のリクエストの操作した人（X-Operator-Name）。
 * Filter が ScopedValue に束縛し、履歴を書く Service がここから読む。引数では運ばない。
 */
public final class OperatorContext {

	public static final String HEADER_NAME = "X-Operator-Name";

	public static final ScopedValue<String> OPERATOR_NAME = ScopedValue.newInstance();

	private OperatorContext() {
	}

	public static String requireRaw() {
		if (!OPERATOR_NAME.isBound()) {
			throw new OperatorNotBoundException();
		}
		return OPERATOR_NAME.get();
	}

}
