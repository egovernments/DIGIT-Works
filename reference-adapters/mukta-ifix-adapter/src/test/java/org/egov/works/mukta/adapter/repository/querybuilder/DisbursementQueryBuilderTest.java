package org.egov.works.mukta.adapter.repository.querybuilder;

import org.egov.works.mukta.adapter.web.models.DisbursementSearchCriteria;
import org.egov.works.mukta.adapter.web.models.DisbursementSearchRequest;
import org.egov.works.mukta.adapter.web.models.Pagination;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisbursementQueryBuilderTest {

    private static final List<String> SORTABLE_COLUMNS = Arrays.asList(
            "id", "programcode", "targetid", "transactionid", "parentid", "accountcode", "status",
            "statusmessage", "netamount", "grossamount",
            "createdtime", "createdby", "lastmodifiedtime", "lastmodifiedby");

    // Limit and offset are always supplied, so the adapter configuration is never consulted.
    private final DisbursementQueryBuilder queryBuilder = new DisbursementQueryBuilder(null);

    private String buildQuery(String sortBy) {
        Pagination pagination = Pagination.builder().limit(10).offSet(0).sortBy(sortBy).build();
        DisbursementSearchRequest request = DisbursementSearchRequest.builder()
                .criteria(DisbursementSearchCriteria.builder().build())
                .pagination(pagination).build();
        return queryBuilder.getDisbursementSearchQuery(request, new ArrayList<>(), null, true);
    }

    @Test
    void sortByIsIgnoredWhenNotASortableColumn() {
        String unsupported = "unknown_column";

        String query = buildQuery(unsupported);

        assertFalse(query.contains(unsupported));
        assertTrue(query.contains("ORDER BY disbursecreatedtime DESC"));
    }

    @Test
    void sortByIsAppliedWhenItIsASortableColumn() {
        assertTrue(buildQuery("netamount").contains("ORDER BY disbursenetamount DESC"));
    }

    @Test
    void sortByIsMatchedCaseInsensitively() {
        assertTrue(buildQuery("programCode").contains("ORDER BY disburseprogramcode DESC"));
    }

    @Test
    void sortByDefaultsToCreatedTimeWhenAbsent() {
        assertTrue(buildQuery(null).contains("ORDER BY disbursecreatedtime DESC"));
    }

    @Test
    void everySortableColumnIsSelectedByTheSearchQuery() {
        for (String column : SORTABLE_COLUMNS) {
            String query = buildQuery(column);

            assertTrue(query.contains("ORDER BY disburse" + column + " DESC"), column + " is not accepted as sortBy");
            assertTrue(query.toLowerCase(Locale.ROOT).matches("(?s).* as disburse" + column + "[, ].*"),
                    "disburse" + column + " is not a column of the search result");
        }
    }
}
