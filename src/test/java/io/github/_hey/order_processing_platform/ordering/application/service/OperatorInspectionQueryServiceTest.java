package io.github._hey.order_processing_platform.ordering.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.github._hey.order_processing_platform.ordering.application.exception.InvalidInspectionListLimitException;
import io.github._hey.order_processing_platform.ordering.application.port.OrderInspectionQueryRepository;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueListResult;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionIssueSummaryView;
import io.github._hey.order_processing_platform.ordering.application.query.InspectionListCursor;
import io.github._hey.order_processing_platform.ordering.application.query.OperatorInspectionCursorCodec;

class OperatorInspectionQueryServiceTest {

    private final OrderInspectionQueryRepository repository = mock(OrderInspectionQueryRepository.class);
    private final OperatorInspectionCursorCodec cursorCodec = mock(OperatorInspectionCursorCodec.class);
    private final OperatorInspectionQueryService service = new OperatorInspectionQueryService(repository, cursorCodec);

    @Test
    void usesDefaultLimitAndCreatesNextCursorWhenMoreResultsExist() {
        List<InspectionIssueSummaryView> fetched = IntStream.rangeClosed(1, 21)
                .mapToObj(index -> issue("issue-" + index, Instant.EPOCH.plusSeconds(index)))
                .toList();
        given(repository.findUnresolvedIssues(null, 21)).willReturn(fetched);
        given(cursorCodec.encode(any())).willReturn("next-cursor");

        InspectionIssueListResult result = service.listUnresolvedInspections(null, null);

        assertThat(result.items()).containsExactlyElementsOf(fetched.subList(0, 20));
        assertThat(result.nextCursor()).isEqualTo("next-cursor");
        verify(repository).findUnresolvedIssues(null, 21);
        verify(cursorCodec).encode(new InspectionListCursor(
                fetched.get(19).detectedAt(), fetched.get(19).id()
        ));
        verify(cursorCodec, never()).decode(any());
    }

    @Test
    void acceptsLimitAtMinimumAndPassesDecodedCursorWithFetchLimit() {
        InspectionListCursor cursor = new InspectionListCursor(Instant.EPOCH, "previous");
        InspectionIssueSummaryView item = issue("current", Instant.EPOCH.plusSeconds(1));
        given(cursorCodec.decode("cursor")).willReturn(cursor);
        given(repository.findUnresolvedIssues(cursor, 2)).willReturn(List.of(item));

        assertThat(service.listUnresolvedInspections(1, "cursor"))
                .isEqualTo(new InspectionIssueListResult(List.of(item), null));
        verify(cursorCodec).decode("cursor");
        verify(repository).findUnresolvedIssues(cursor, 2);
        verify(cursorCodec, never()).encode(any());
    }

    @Test
    void acceptsLimitAtMaximumAndPassesDecodedCursorWithFetchLimit() {
        InspectionListCursor cursor = new InspectionListCursor(Instant.EPOCH, "previous");
        InspectionIssueSummaryView item = issue("current", Instant.EPOCH.plusSeconds(1));
        given(cursorCodec.decode("cursor")).willReturn(cursor);
        given(repository.findUnresolvedIssues(cursor, 101)).willReturn(List.of(item));

        assertThat(service.listUnresolvedInspections(100, "cursor"))
                .isEqualTo(new InspectionIssueListResult(List.of(item), null));
        verify(cursorCodec).decode("cursor");
        verify(repository).findUnresolvedIssues(cursor, 101);
        verify(cursorCodec, never()).encode(any());
    }

    @Test
    void returnsNullNextCursorWhenResultCountEqualsLimit() {
        List<InspectionIssueSummaryView> views = List.of(
                issue("issue-001", Instant.EPOCH),
                issue("issue-002", Instant.EPOCH.plusSeconds(1))
        );
        given(repository.findUnresolvedIssues(null, 3)).willReturn(views);

        InspectionIssueListResult result = service.listUnresolvedInspections(2, null);

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(repository).findUnresolvedIssues(null, 3);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void returnsNullNextCursorOnLastPageAndDecodesProvidedCursor() {
        InspectionListCursor cursor = new InspectionListCursor(Instant.EPOCH, "issue-003");
        List<InspectionIssueSummaryView> views = List.of(issue("issue-004", Instant.EPOCH.plusSeconds(1)));
        given(cursorCodec.decode("cursor")).willReturn(cursor);
        given(repository.findUnresolvedIssues(cursor, 3)).willReturn(views);

        InspectionIssueListResult result = service.listUnresolvedInspections(2, "cursor");

        assertThat(result.items()).containsExactlyElementsOf(views);
        assertThat(result.nextCursor()).isNull();
        verify(cursorCodec).decode("cursor");
        verify(repository).findUnresolvedIssues(cursor, 3);
        verify(cursorCodec, never()).encode(any());
    }

    @Test
    void returnsEmptyInspectionListWhenNoInspectionsExist() {
        given(repository.findUnresolvedIssues(null, 21)).willReturn(List.of());

        assertThat(service.listUnresolvedInspections(null, null))
                .isEqualTo(new InspectionIssueListResult(List.of(), null));
        verify(repository).findUnresolvedIssues(null, 21);
        verifyNoInteractions(cursorCodec);
    }

    @Test
    void rejectsLimitBelowMinimum() {
        assertThatThrownBy(() -> service.listUnresolvedInspections(0, "invalid cursor"))
                .isInstanceOf(InvalidInspectionListLimitException.class);
        verifyNoInteractions(repository, cursorCodec);
    }

    @Test
    void rejectsLimitAboveMaximum() {
        assertThatThrownBy(() -> service.listUnresolvedInspections(101, "invalid cursor"))
                .isInstanceOf(InvalidInspectionListLimitException.class);
        verifyNoInteractions(repository, cursorCodec);
    }

    private static InspectionIssueSummaryView issue(String id, Instant detectedAt) {
        return new InspectionIssueSummaryView(id, null, null, "INVALID_MESSAGE", "Invalid message", detectedAt);
    }
}
