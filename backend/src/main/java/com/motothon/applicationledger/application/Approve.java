package com.motothon.applicationledger.application;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 承認。審査中から承認へだけ進める。承認のあとには進めない。
 */
public final class Approve extends StatusChange {

	public Approve() {
		super(ApplicationStatus.APPROVED);
	}

	@Override
	protected ApplicationStatus allowedFrom() {
		return ApplicationStatus.IN_REVIEW;
	}

}
