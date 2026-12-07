package io.github._hey.order_processing_platform.ordering.presentation.rest;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListCursorException;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueListResult;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.service.OperatorInspectionQueryService;

@WebMvcTest(OperatorInspectionQueryController.class)
class OperatorInspectionQueryControllerTest {

    private static final String PATH = "/operator/inspections";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OperatorInspectionQueryService service;

    @Test
    void listsUnresolvedInspectionsAndIncludesNullOrderFields() throws Exception {
        var item = new InspectionIssueSummaryView(
                "00000000-0000-0000-0000-000000000001", null, null, "INVALID_MESSAGE",
                "Invalid message payload", Instant.parse("2026-01-01T00:00:00Z")
        );
        given(service.listUnresolvedInspections(1, "cursor"))
                .willReturn(new InspectionIssueListResult(List.of(item), "next-cursor"));

        mockMvc.perform(get(PATH).param("limit", "1").param("cursor", "cursor"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {
                          "items": [{
                            "id": "00000000-0000-0000-0000-000000000001",
                            "orderId": null,
                            "orderStatus": null,
                            "issueType": "INVALID_MESSAGE",
                            "issueReason": "Invalid message payload",
                            "detectedAt": "2026-01-01T00:00:00Z"
                          }],
                          "nextCursor": "next-cursor"
                        }
                        """, JsonCompareMode.STRICT));

        verify(service).listUnresolvedInspections(1, "cursor");
    }

    @Test
    void returnsEmptyListWithNullCursorWhenParametersAreOmitted() throws Exception {
        given(service.listUnresolvedInspections(null, null)).willReturn(new InspectionIssueListResult(List.of(), null));

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items":[],"nextCursor":null}
                        """, JsonCompareMode.STRICT));

        verify(service).listUnresolvedInspections(null, null);
    }

    @Test
    void acceptsLimitAtMinimum() throws Exception {
        given(service.listUnresolvedInspections(1, null)).willReturn(new InspectionIssueListResult(List.of(), null));

        mockMvc.perform(get(PATH).param("limit", "1"))
                .andExpect(status().isOk());

        verify(service).listUnresolvedInspections(1, null);
    }

    @Test
    void acceptsLimitAtMaximum() throws Exception {
        given(service.listUnresolvedInspections(100, null)).willReturn(new InspectionIssueListResult(List.of(), null));

        mockMvc.perform(get(PATH).param("limit", "100"))
                .andExpect(status().isOk());

        verify(service).listUnresolvedInspections(100, null);
    }

    @Test
    void returnsValidationProblemForLimitBelowMinimum() throws Exception {
        expectValidationProblem(mockMvc.perform(get(PATH).param("limit", "0")),
                "limit must be between 1 and 100");

        verifyNoInteractions(service);
    }

    @Test
    void returnsValidationProblemForLimitAboveMaximum() throws Exception {
        expectValidationProblem(mockMvc.perform(get(PATH).param("limit", "101")),
                "limit must be between 1 and 100");

        verifyNoInteractions(service);
    }

    @Test
    void returnsValidationProblemForNonIntegerLimit() throws Exception {
        expectValidationProblem(mockMvc.perform(get(PATH).param("limit", "abc")),
                "limit must be an integer");

        verifyNoInteractions(service);
    }

    @Test
    void returnsValidationProblemForInvalidCursor() throws Exception {
        given(service.listUnresolvedInspections(null, "invalid")).willThrow(new InvalidInspectionListCursorException());

        expectValidationProblem(mockMvc.perform(get(PATH).param("cursor", "invalid")), "cursor is invalid");
    }

    @Test
    void returnsInternalServerErrorProblemDetailsForUnexpectedFailure() throws Exception {
        given(service.listUnresolvedInspections(null, null)).willThrow(new IllegalStateException("unexpected"));

        mockMvc.perform(get(PATH))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/internal-server-error"))
                .andExpect(jsonPath("$.status").value(500));
    }

    private static void expectValidationProblem(ResultActions response, String message) throws Exception {
        response.andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"))
                .andExpect(jsonPath("$.title").value("Request validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more request parameters are invalid."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].detail").value(message));
    }
}
