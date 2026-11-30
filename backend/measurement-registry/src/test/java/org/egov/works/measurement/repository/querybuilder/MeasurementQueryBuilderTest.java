package org.egov.works.measurement.repository.querybuilder;

import org.egov.works.measurement.web.models.MeasurementCriteria;
import org.egov.works.measurement.web.models.MeasurementSearchRequest;
import org.egov.works.measurement.web.models.Pagination;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeasurementQueryBuilderTest {

    private static final List<String> SORTABLE_COLUMNS = Arrays.asList(
            "id", "tenantid", "mbnumber", "referenceid", "phyrefnumber", "entrydate", "isactive",
            "createdtime", "lastmodifiedtime");

    // Limit and offset are always supplied, so the configuration bean is never consulted.
    private final MeasurementQueryBuilder queryBuilder = new MeasurementQueryBuilder();

    private String buildQuery(String sortBy) {
        MeasurementCriteria criteria = MeasurementCriteria.builder().tenantId("pb.amritsar").build();
        Pagination pagination = Pagination.builder().limit(10).offSet(0).sortBy(sortBy).build();
        MeasurementSearchRequest request = MeasurementSearchRequest.builder()
                .criteria(criteria).pagination(pagination).build();
        return queryBuilder.getMeasurementSearchQuery(criteria, new ArrayList<>(), request, false);
    }

    @Test
    void sortByIsIgnoredWhenNotASortableColumn() {
        String unsupported = "unknown_column";

        String query = buildQuery(unsupported);

        assertFalse(query.contains(unsupported));
        assertTrue(query.contains("ORDER BY createdtime DESC"));
    }

    @Test
    void sortByIsAppliedWhenItIsASortableColumn() {
        assertTrue(buildQuery("entrydate").contains("ORDER BY entrydate DESC"));
    }

    @Test
    void sortByIsMatchedCaseInsensitively() {
        assertTrue(buildQuery("mbNumber").contains("ORDER BY mbnumber DESC"));
    }

    @Test
    void sortByDefaultsToCreatedTimeWhenAbsent() {
        assertTrue(buildQuery(null).contains("ORDER BY createdtime DESC"));
    }

    @Test
    void everySortableColumnIsSelectedByTheSearchQuery() {
        for (String column : SORTABLE_COLUMNS) {
            String query = buildQuery(column);

            assertTrue(query.contains("ORDER BY " + column + " DESC"), column + " is not accepted as sortBy");
            assertTrue(query.toLowerCase(Locale.ROOT).contains(" as " + column + ","),
                    column + " is not a column of the search result");
        }
    }
}
