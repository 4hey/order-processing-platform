package io.github._hey.order_processing_platform.ordering.presentation.rest;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueListResult;
import io.github._hey.order_processing_platform.ordering.application.service.OperatorInspectionQueryService;

@RestController
@Validated
@RequestMapping("/operator/inspections")
public class OperatorInspectionQueryController {

    private final OperatorInspectionQueryService operatorInspectionQueryService;

    public OperatorInspectionQueryController(OperatorInspectionQueryService operatorInspectionQueryService) {
        this.operatorInspectionQueryService = operatorInspectionQueryService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<InspectionIssueListResponse> listUnresolvedInspections(
            @RequestParam(required = false) @Min(value = 1, message = "limit must be between 1 and 100")
            @Max(value = 100, message = "limit must be between 1 and 100") Integer limit,
            @RequestParam(required = false) String cursor
    ) {
        InspectionIssueListResult result = operatorInspectionQueryService.listUnresolvedInspections(limit, cursor);
        return ResponseEntity.ok(new InspectionIssueListResponse(
                result.items().stream()
                        .map(item -> new InspectionIssueListResponse.InspectionIssueSummaryResponse(
                                item.id(), item.orderId(), item.orderStatus(), item.issueType(),
                                item.issueReason(), item.detectedAt()
                        ))
                        .toList(),
                result.nextCursor()
        ));
    }
}
