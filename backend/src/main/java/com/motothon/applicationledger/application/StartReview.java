package com.motothon.applicationledger.application;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 審査開始。受付から審査中へだけ進める。
 */
public final class StartReview extends StatusChange {

	public StartReview() {
		super(ApplicationStatus.IN_REVIEW);
	}

	@Override
	protected ApplicationStatus allowedFrom() {
		return ApplicationStatus.RECEIVED;
	}

}
