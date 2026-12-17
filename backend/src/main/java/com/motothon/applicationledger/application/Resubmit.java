package com.motothon.applicationledger.application;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 再提出。差戻しから受付へ戻すだけ。申請の内容は書き換えない。
 */
public final class Resubmit extends StatusChange {

	public Resubmit() {
		super(ApplicationStatus.RECEIVED);
	}

	@Override
	protected ApplicationStatus allowedFrom() {
		return ApplicationStatus.RETURNED;
	}

}
