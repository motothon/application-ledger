package com.motothon.applicationledger.application;

import java.util.List;

public class InvalidInputException extends RuntimeException {

	private final List<InputError> errors;

	public InvalidInputException(List<InputError> errors) {
		super("invalid input");
		this.errors = List.copyOf(errors);
	}

	public List<InputError> getErrors() {
		return errors;
	}

}
