package com.motothon.applicationledger.web;

/**
 * 状態変更 API は T6 の範囲。生成インターフェースのメソッドは実装クラスに必要だが、遷移はしない。
 */
public class StatusChangeNotImplementedException extends RuntimeException {

	public StatusChangeNotImplementedException() {
		super("status change is not implemented");
	}

}
