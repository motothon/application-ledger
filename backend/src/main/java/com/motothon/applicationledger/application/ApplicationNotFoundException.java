package com.motothon.applicationledger.application;

public class ApplicationNotFoundException extends RuntimeException {

	public ApplicationNotFoundException(long id) {
		super("application not found: " + id);
	}

}
