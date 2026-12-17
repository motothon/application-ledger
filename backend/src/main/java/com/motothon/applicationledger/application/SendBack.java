package com.motothon.applicationledger.application;

import java.util.List;

import com.motothon.applicationledger.api.model.ApplicationStatus;

/**
 * 差戻し。審査中からだけ進める。理由は空白だけや上限超えでは作れない。
 */
public final class SendBack extends StatusChange {

	static final int REASON_MAX = 500;

	private final String reason;

	public SendBack(String reason) {
		// Flexible Constructor Bodies: 理由を super(...) より前に確かめる。
		// ここで例外になると、このオブジェクトは呼び出し元に渡らない。
		if (reason == null || reason.isEmpty()) {
			throw new InvalidInputException(List.of(new InputError("reason", "必須です")));
		}
		if (reason.strip().isEmpty()) {
			throw new InvalidInputException(List.of(new InputError("reason", "空白のみは指定できません")));
		}
		if (reason.length() > REASON_MAX) {
			throw new InvalidInputException(List.of(
					new InputError("reason", REASON_MAX + "文字以内で指定してください")));
		}
		super(ApplicationStatus.RETURNED);
		this.reason = reason;
	}

	@Override
	public String reason() {
		return reason;
	}

	@Override
	protected ApplicationStatus allowedFrom() {
		return ApplicationStatus.IN_REVIEW;
	}

}
