package com.motothon.applicationledger.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

import com.motothon.applicationledger.api.model.StatusChangeRequest;

/**
 * 契約（OpenAPI）の権限表。トークンの roles（realm のロール名そのまま）で許す操作を決める。
 * <ul>
 * <li>一覧・詳細: applicant または approver</li>
 * <li>登録: applicant</li>
 * <li>状態変更: 行き先が RECEIVED（差戻しからの再申請）なら applicant、IN_REVIEW・APPROVED・RETURNED なら approver</li>
 * </ul>
 * 状態変更は行き先だけで決める。申請があるか、今の状態が何かは見ない。
 */
@Component("accessPolicy")
public class AccessPolicy {

	static final String APPLICANT = "ROLE_applicant";

	static final String APPROVER = "ROLE_approver";

	public boolean canRead(Authentication authentication) {
		return has(authentication, APPLICANT) || has(authentication, APPROVER);
	}

	public boolean canRegister(Authentication authentication) {
		return has(authentication, APPLICANT);
	}

	public boolean canChangeStatus(Authentication authentication, StatusChangeRequest request) {
		if (request == null || request.getToStatus() == null) {
			return false;
		}
		return switch (request.getToStatus()) {
			case RECEIVED -> has(authentication, APPLICANT);
			case IN_REVIEW, APPROVED, RETURNED -> has(authentication, APPROVER);
		};
	}

	private static boolean has(Authentication authentication, String authority) {
		if (authentication == null || !authentication.isAuthenticated()) {
			return false;
		}
		for (GrantedAuthority granted : authentication.getAuthorities()) {
			if (authority.equals(granted.getAuthority())) {
				return true;
			}
		}
		return false;
	}

}
