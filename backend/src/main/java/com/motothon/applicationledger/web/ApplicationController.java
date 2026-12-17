package com.motothon.applicationledger.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import com.motothon.applicationledger.api.DefaultApi;
import com.motothon.applicationledger.api.model.ApplicationDetail;
import com.motothon.applicationledger.api.model.ApplicationPage;
import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.CreateApplicationRequest;
import com.motothon.applicationledger.api.model.StatusChangeRequest;
import com.motothon.applicationledger.application.ApplicationService;

@RestController
public class ApplicationController implements DefaultApi {

	private final ApplicationService applicationService;

	public ApplicationController(ApplicationService applicationService) {
		this.applicationService = applicationService;
	}

	@Override
	public ResponseEntity<ApplicationDetail> createApplication(
			String xOperatorName,
			CreateApplicationRequest createApplicationRequest) {
		// xOperatorName は生成インターフェースの引数。Service へは渡さない。
		// OperatorNameFilter がリクエストの間だけ ScopedValue に束縛し、履歴を書く処理が読む。
		ApplicationDetail created = applicationService.create(createApplicationRequest);
		return ResponseEntity.status(HttpStatus.CREATED).body(created);
	}

	@Override
	public ResponseEntity<ApplicationPage> listApplications(
			ApplicationStatus status,
			Integer page,
			Integer size) {
		return ResponseEntity.ok(applicationService.list(status, page, size));
	}

	@Override
	public ResponseEntity<ApplicationDetail> getApplication(Long id) {
		return ResponseEntity.ok(applicationService.get(id));
	}

	@Override
	public ResponseEntity<ApplicationDetail> changeApplicationStatus(
			Long id,
			String xOperatorName,
			StatusChangeRequest statusChangeRequest) {
		// xOperatorName は生成インターフェースの引数。Service へは渡さない。
		// OperatorNameFilter がリクエストの間だけ ScopedValue に束縛し、履歴を書く処理が読む。
		ApplicationDetail updated = applicationService.changeStatus(id, statusChangeRequest);
		return ResponseEntity.ok(updated);
	}

}
