package com.motothon.applicationledger.application;

import java.util.List;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 状態変更の種類。許される遷移は子が1つずつ持つ。
 * 差戻しだけは理由が要るので、{@link SendBack} が super(...) より前に確かめる。
 * 単なるデータの入れ物で足りる場所は record のままにする。
 */
public abstract sealed class StatusChange permits StartReview, Approve, SendBack, Resubmit {

	private final ApplicationStatus toStatus;

	protected StatusChange(ApplicationStatus toStatus) {
		this.toStatus = toStatus;
	}

	public final ApplicationStatus toStatus() {
		return toStatus;
	}

	/**
	 * 履歴に残す理由。差戻し以外は null（リクエストに付いていても使わない）。
	 */
	public String reason() {
		return null;
	}

	public final boolean isAllowedFrom(ApplicationStatus from) {
		return allowedFrom() == from;
	}

	protected abstract ApplicationStatus allowedFrom();

	public static StatusChange of(ApplicationStatus toStatus, String reason) {
		if (toStatus == null) {
			throw new InvalidInputException(List.of(new InputError("toStatus", "必須です")));
		}
		return switch (toStatus) {
			case IN_REVIEW -> new StartReview();
			case APPROVED -> new Approve();
			case RETURNED -> new SendBack(reason);
			case RECEIVED -> new Resubmit();
		};
	}

}
