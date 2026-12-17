package com.motothon.applicationledger.operator;

/**
 * 履歴を書く処理が、リクエストに束縛された操作した人を読めなかったときに投げる。
 * HTTP の入口では 400 に翻訳する。束縛せずに直接呼んだテストでは、この例外のまま届く。
 */
public class OperatorNotBoundException extends IllegalStateException {

	public OperatorNotBoundException() {
		super("操作した人が ScopedValue に束縛されていません");
	}

}
