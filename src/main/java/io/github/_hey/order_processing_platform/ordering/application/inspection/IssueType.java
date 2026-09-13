package io.github._hey.order_processing_platform.ordering.application.inspection;

public enum IssueType {

	OUTBOX_PUBLISH_FAILED,
	CONFLICTING_MESSAGE,
	INVALID_MESSAGE,
	STUCK_ORDER,
	FOLLOW_UP_PROCESS_FAILED
}
