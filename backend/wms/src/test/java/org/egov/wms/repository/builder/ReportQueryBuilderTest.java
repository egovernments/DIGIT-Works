package org.egov.wms.repository.builder;

import org.egov.wms.web.model.Job.ReportSearchCriteria;
import org.egov.wms.web.model.Job.ReportSearchRequest;
import org.egov.works.services.common.models.expense.Pagination;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportQueryBuilderTest {

    private static final List<String> SORTABLE_COLUMNS = Arrays.asList(
            "id", "tenantid", "number", "name", "status", "filestoreid",
            "createdby", "lastmodifiedby", "createdtime", "lastmodifiedtime");

    // Limit and offset are always supplied, so the search configuration is never consulted.
    private final ReportQueryBuilder queryBuilder = new ReportQueryBuilder(null);

    private String buildQuery(String sortBy) {
        Pagination pagination = Pagination.builder().limit(10).offSet(0).sortBy(sortBy).build();
        ReportSearchRequest request = ReportSearchRequest.builder()
                .reportSearchCriteria(ReportSearchCriteria.builder().tenantId("pb.amritsar").build())
                .pagination(pagination).build();
        return queryBuilder.getReportJobQuery(request, new ArrayList<>(), false);
    }

    @Test
    void sortByIsIgnoredWhenNotASortableColumn() {
        String unsupported = "unknown_column";

        String query = buildQuery(unsupported);

        assertFalse(query.contains(unsupported));
        assertTrue(query.contains("ORDER BY reportcreatedtime DESC"));
    }

    @Test
    void sortByIsAppliedWhenItIsASortableColumn() {
        assertTrue(buildQuery("number").contains("ORDER BY reportnumber DESC"));
    }

    @Test
    void sortByIsMatchedCaseInsensitively() {
        assertTrue(buildQuery("fileStoreId").contains("ORDER BY reportfilestoreid DESC"));
    }

    @Test
    void sortByDefaultsToCreatedTimeWhenAbsent() {
        assertTrue(buildQuery(null).contains("ORDER BY reportcreatedtime DESC"));
    }

    @Test
    void everySortableColumnIsSelectedByTheSearchQuery() {
        for (String column : SORTABLE_COLUMNS) {
            String query = buildQuery(column);

            assertTrue(query.contains("ORDER BY report" + column + " DESC"), column + " is not accepted as sortBy");
            assertTrue(query.toLowerCase(Locale.ROOT).matches("(?s).* as report" + column + "[, ].*"),
                    "report" + column + " is not a column of the search result");
        }
    }
}
