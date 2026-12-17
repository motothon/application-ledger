package com.motothon.applicationledger.operator;

/**
 * 今のリクエストの操作した人（アクセストークンの name）。
 * {@link JwtOperatorFilter} が検証済みの名前を ScopedValue に束縛し、履歴を書く Service がここから読む。引数では運ぶ必要がない。
 */
public final class OperatorContext {

	public static final ScopedValue<String> OPERATOR_NAME = ScopedValue.newInstance();

	private OperatorContext() {
	}

	public static String require() {
		if (!OPERATOR_NAME.isBound()) {
			throw new OperatorNotBoundException();
		}
		return OPERATOR_NAME.get();
	}

}
