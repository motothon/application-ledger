package com.motothon.applicationledger.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.StatusChangeRequest;

/**
 * 契約の権限表を、操作ごと・ロールごとの全組み合わせで確かめる。
 * ロールは applicant、approver、ロールなしの3通り。
 */
class AccessPolicyTest {

	private final AccessPolicy policy = new AccessPolicy();

	@ParameterizedTest(name = "{0}: read={1} register={2}")
	@CsvSource({
			"applicant,true,true",
			"approver,true,false",
			"none,false,false"
	})
	void readAndRegister(String role, boolean read, boolean register) {
		Authentication authentication = authenticated(role);
		assertThat(policy.canRead(authentication)).isEqualTo(read);
		assertThat(policy.canRegister(authentication)).isEqualTo(register);
	}

	@ParameterizedTest(name = "to {0}: applicant={1} approver={2} none={3}")
	@CsvSource({
			"RECEIVED,true,false,false",
			"IN_REVIEW,false,true,false",
			"APPROVED,false,true,false",
			"RETURNED,false,true,false"
	})
	void changeStatusByDestination(ApplicationStatus to, boolean applicant, boolean approver, boolean none) {
		StatusChangeRequest request = new StatusChangeRequest().toStatus(to).version(0L);
		assertThat(policy.canChangeStatus(authenticated("applicant"), request)).isEqualTo(applicant);
		assertThat(policy.canChangeStatus(authenticated("approver"), request)).isEqualTo(approver);
		assertThat(policy.canChangeStatus(authenticated("none"), request)).isEqualTo(none);
	}

	@Test
	void bothRolesAllowEverythingTheEitherRoleAllows() {
		Authentication both = authenticated("applicant", "approver");
		assertThat(policy.canRead(both)).isTrue();
		assertThat(policy.canRegister(both)).isTrue();
		for (ApplicationStatus to : ApplicationStatus.values()) {
			assertThat(policy.canChangeStatus(both, new StatusChangeRequest().toStatus(to).version(0L))).isTrue();
		}
	}

	@Test
	void roleNamesAreExactAndCaseSensitive() {
		for (String name : List.of("APPLICANT", "Approver", "ROLE_applicant", "applicant ", "admin")) {
			Authentication authentication = authenticated(name);
			assertThat(policy.canRead(authentication)).as(name).isFalse();
			assertThat(policy.canRegister(authentication)).as(name).isFalse();
		}
	}

	@Test
	void missingRequestOrDestinationIsDenied() {
		Authentication both = authenticated("applicant", "approver");
		assertThat(policy.canChangeStatus(both, null)).isFalse();
		assertThat(policy.canChangeStatus(both, new StatusChangeRequest().version(0L))).isFalse();
	}

	@Test
	void unauthenticatedAndMissingAuthenticationAreDenied() {
		TestingAuthenticationToken anonymous = new TestingAuthenticationToken("x", "y", "ROLE_applicant");
		anonymous.setAuthenticated(false);
		StatusChangeRequest request = new StatusChangeRequest().toStatus(ApplicationStatus.RECEIVED).version(0L);
		assertThat(policy.canRead(anonymous)).isFalse();
		assertThat(policy.canRead(null)).isFalse();
		assertThat(policy.canRegister(null)).isFalse();
		assertThat(policy.canChangeStatus(anonymous, request)).isFalse();
		assertThat(policy.canChangeStatus(null, request)).isFalse();
	}

	private static Authentication authenticated(String... roles) {
		String[] authorities = Arrays.stream(roles).map(role -> "ROLE_" + role).toArray(String[]::new);
		if (roles.length == 1 && roles[0].equals("none")) {
			authorities = new String[0];
		}
		return new TestingAuthenticationToken("user", "n/a", authorities);
	}

}
