package com.motothon.applicationledger.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

import com.motothon.applicationledger.api.DefaultApi;
import com.motothon.applicationledger.api.model.ApplicationDetail;
import com.motothon.applicationledger.api.model.ApplicationPage;
import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.CreateApplicationRequest;
import com.motothon.applicationledger.api.model.StatusChangeRequest;
import com.motothon.applicationledger.application.ApplicationService;

/**
 * 操作者名はトークンの name から JwtOperatorFilter が束縛する。権限は @PreAuthorize で判定する。
 * メソッドの引数（本文・パス・クエリ）が解釈された後で呼ばれるので、形式の誤り（400）は権限（403）より先、
 * 権限（403）は Service の申請の有無の確認（404）より先に返る。
 */
@RestController
public class ApplicationController implements DefaultApi {

	private final ApplicationService applicationService;

	public ApplicationController(ApplicationService applicationService) {
		this.applicationService = applicationService;
	}

	@Override
	@PreAuthorize("@accessPolicy.canRegister(authentication)")
	public ResponseEntity<ApplicationDetail> createApplication(CreateApplicationRequest createApplicationRequest) {
		ApplicationDetail created = applicationService.create(createApplicationRequest);
		return ResponseEntity.status(HttpStatus.CREATED).body(created);
	}

	@Override
	@PreAuthorize("@accessPolicy.canRead(authentication)")
	public ResponseEntity<ApplicationPage> listApplications(
			ApplicationStatus status,
			Integer page,
			Integer size) {
		return ResponseEntity.ok(applicationService.list(status, page, size));
	}

	@Override
	@PreAuthorize("@accessPolicy.canRead(authentication)")
	public ResponseEntity<ApplicationDetail> getApplication(Long id) {
		return ResponseEntity.ok(applicationService.get(id));
	}

	@Override
	@PreAuthorize("@accessPolicy.canChangeStatus(authentication, #statusChangeRequest)")
	public ResponseEntity<ApplicationDetail> changeApplicationStatus(
			Long id,
			StatusChangeRequest statusChangeRequest) {
		ApplicationDetail updated = applicationService.changeStatus(id, statusChangeRequest);
		return ResponseEntity.ok(updated);
	}

}
