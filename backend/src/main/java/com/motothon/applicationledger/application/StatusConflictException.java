package com.motothon.applicationledger.application;

/**
 * 許されない遷移、または version が今の行と違う。HTTP では 409。
 */
public class StatusConflictException extends RuntimeException {

	public StatusConflictException(String detail) {
		super(detail);
	}

}
