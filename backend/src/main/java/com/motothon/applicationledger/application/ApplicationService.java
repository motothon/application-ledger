package com.motothon.applicationledger.application;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.motothon.applicationledger.api.model.ApplicationDetail;
import com.motothon.applicationledger.api.model.ApplicationPage;
import com.motothon.applicationledger.api.model.ApplicationStatus;
import com.motothon.applicationledger.api.model.ApplicationSummary;
import com.motothon.applicationledger.api.model.CreateApplicationRequest;
import com.motothon.applicationledger.api.model.StatusHistory;
import com.motothon.applicationledger.operator.OperatorContext;

/**
 * 申請の登録・一覧・詳細。入力チェック、受付状態、番号、履歴の正はここ。
 * Entity ではなく API モデルを返す。操作した人は引数で受け取らず {@link OperatorContext} から読む。
 */
@Service
public class ApplicationService {

	static final int APPLICANT_NAME_MAX = 100;

	static final int TITLE_MAX = 200;

	static final int BODY_MAX = 4000;

	static final int OPERATOR_NAME_MAX = 100;

	static final int DEFAULT_PAGE = 0;

	static final int DEFAULT_PAGE_SIZE = 20;

	static final int MAX_PAGE_SIZE = 100;

	static final long INITIAL_VERSION = 0L;

	private final ApplicationRepository applications;

	private final StatusHistoryRepository histories;

	private final Clock clock;

	public ApplicationService(
			ApplicationRepository applications,
			StatusHistoryRepository histories,
			Clock clock) {
		this.applications = applications;
		this.histories = histories;
		this.clock = clock;
	}

	@Transactional
	public ApplicationDetail create(CreateApplicationRequest request) {
		rejectInvalidBody(request);
		// 不正な操作者では INSERT しない。名前そのものは履歴メソッドが ScopedValue から読む。
		ensureOperatorValid();
		OffsetDateTime now = OffsetDateTime.now(clock);
		String applicationNo = ApplicationNumbers.format(applications.nextSequenceValue());
		long id = applications.insert(
				applicationNo,
				request.getApplicantName(),
				request.getTitle(),
				request.getBody(),
				ApplicationStatus.RECEIVED.getValue(),
				INITIAL_VERSION,
				now,
				now);
		writeInitialHistory(id, now);
		return get(id);
	}

	@Transactional(readOnly = true)
	public ApplicationPage list(ApplicationStatus status, Integer page, Integer size) {
		int pageIndex = page == null ? DEFAULT_PAGE : page;
		int pageSize = size == null ? DEFAULT_PAGE_SIZE : size;
		List<InputError> errors = new ArrayList<>();
		if (pageIndex < 0) {
			errors.add(new InputError("page", "0以上で指定してください"));
		}
		if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
			errors.add(new InputError("size", "1以上100以下で指定してください"));
		}
		if (!errors.isEmpty()) {
			throw new InvalidInputException(errors);
		}
		String statusFilter = status == null ? null : status.getValue();
		long totalElements = applications.count(statusFilter);
		List<ApplicationSummary> items = applications.findPage(statusFilter, pageIndex, pageSize).stream()
				.map(ApplicationService::toSummary)
				.toList();
		ApplicationPage result = new ApplicationPage();
		result.setItems(items);
		result.setPage(pageIndex);
		result.setSize(pageSize);
		result.setTotalElements(totalElements);
		result.setTotalPages(totalPages(totalElements, pageSize));
		return result;
	}

	@Transactional(readOnly = true)
	public ApplicationDetail get(long id) {
		ApplicationDetailRow row = applications.findById(id)
				.orElseThrow(() -> new ApplicationNotFoundException(id));
		List<StatusHistory> history = histories.findByApplicationId(id).stream()
				.map(ApplicationService::toHistory)
				.toList();
		return toDetail(row, history);
	}

	/**
	 * 登録時の履歴を1件追加する。changedBy は引数にせず、束縛された操作した人を読む。
	 * 束縛されていないと呼んだ時点で {@link com.motothon.applicationledger.operator.OperatorNotBoundException} になる。
	 */
	void writeInitialHistory(long applicationId, OffsetDateTime changedAt) {
		String changedBy = currentOperatorName();
		histories.insert(
				applicationId,
				null,
				ApplicationStatus.RECEIVED.getValue(),
				changedBy,
				null,
				changedAt);
	}

	private void ensureOperatorValid() {
		currentOperatorName();
	}

	private String currentOperatorName() {
		String raw = OperatorContext.requireRaw();
		if (isWhitespaceOnly(raw)) {
			throw new InvalidInputException(List.of(
					new InputError(OperatorContext.HEADER_NAME, "空白のみは指定できません")));
		}
		String name = raw.strip();
		if (name.length() > OPERATOR_NAME_MAX) {
			throw new InvalidInputException(List.of(
					new InputError(OperatorContext.HEADER_NAME, "100文字以内で指定してください")));
		}
		return name;
	}

	private static void rejectInvalidBody(CreateApplicationRequest request) {
		List<InputError> errors = new ArrayList<>();
		if (request == null) {
			errors.add(new InputError("applicantName", "必須です"));
			errors.add(new InputError("title", "必須です"));
			errors.add(new InputError("body", "必須です"));
			throw new InvalidInputException(errors);
		}
		checkText(errors, "applicantName", request.getApplicantName(), APPLICANT_NAME_MAX);
		checkText(errors, "title", request.getTitle(), TITLE_MAX);
		checkText(errors, "body", request.getBody(), BODY_MAX);
		if (!errors.isEmpty()) {
			throw new InvalidInputException(errors);
		}
	}

	private static void checkText(List<InputError> errors, String field, String value, int max) {
		if (value == null || value.isEmpty()) {
			errors.add(new InputError(field, "必須です"));
			return;
		}
		if (isWhitespaceOnly(value)) {
			errors.add(new InputError(field, "空白のみは指定できません"));
			return;
		}
		if (value.length() > max) {
			errors.add(new InputError(field, max + "文字以内で指定してください"));
		}
	}

	private static boolean isWhitespaceOnly(String value) {
		return value.strip().isEmpty();
	}

	private static int totalPages(long totalElements, int size) {
		if (totalElements == 0) {
			return 0;
		}
		long pages = (totalElements + size - 1) / size;
		return pages > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) pages;
	}

	private static ApplicationSummary toSummary(ApplicationSummaryRow row) {
		ApplicationSummary summary = new ApplicationSummary();
		summary.setId(row.id());
		summary.setApplicationNo(row.applicationNo());
		summary.setApplicantName(row.applicantName());
		summary.setTitle(row.title());
		summary.setStatus(ApplicationStatus.fromValue(row.status()));
		summary.setVersion(row.version());
		summary.setCreatedAt(row.createdAt());
		summary.setUpdatedAt(row.updatedAt());
		return summary;
	}

	private static ApplicationDetail toDetail(ApplicationDetailRow row, List<StatusHistory> history) {
		ApplicationDetail detail = new ApplicationDetail();
		detail.setId(row.id());
		detail.setApplicationNo(row.applicationNo());
		detail.setApplicantName(row.applicantName());
		detail.setTitle(row.title());
		detail.setStatus(ApplicationStatus.fromValue(row.status()));
		detail.setVersion(row.version());
		detail.setCreatedAt(row.createdAt());
		detail.setUpdatedAt(row.updatedAt());
		detail.setBody(row.body());
		detail.setHistory(history);
		return detail;
	}

	private static StatusHistory toHistory(StatusHistoryRow row) {
		StatusHistory history = new StatusHistory();
		history.setId(row.id());
		history.setFromStatus(row.fromStatus() == null ? null : ApplicationStatus.fromValue(row.fromStatus()));
		history.setToStatus(ApplicationStatus.fromValue(row.toStatus()));
		history.setChangedBy(row.changedBy());
		history.setReason(row.reason());
		history.setChangedAt(row.changedAt());
		return history;
	}

}
