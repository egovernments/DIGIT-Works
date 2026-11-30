package org.egov.repository.querybuilder;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.egov.util.MusterRollServiceUtil;
import org.egov.web.models.MusterRollSearchCriteria;
import org.egov.works.services.common.models.expense.Pagination;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.egov.common.utils.MultiStateInstanceUtil.SCHEMA_REPLACE_STRING;

@Component
@Slf4j
public class MusterRollQueryBuilder {

    private final MusterRollServiceUtil musterRollServiceUtil;


    private static final String FETCH_MUSTER_ROLL_QUERY = "SELECT muster.id,muster.tenant_id,muster.musterroll_number,muster.attendance_register_id,muster.status,muster.musterroll_status,muster.start_date,muster.end_date,muster.billing_period_id,muster.createdby,muster.lastmodifiedby,muster.createdtime,muster.lastmodifiedtime,muster.additionaldetails,muster.reference_id,muster.service_code,"+
            "ind.id AS summaryId,ind.muster_roll_id AS indMusterId,ind.individual_id AS IndividualId, ind.total_registrations as totalRegistrations, ind.total_interventions as totalInterventions, ind.tag as tag,ind.role as role,ind.actual_total_attendance AS actualTotalAttendance,ind.additionaldetails AS indAddlDetails,ind.createdby AS indCreatedBy,ind.lastmodifiedby AS indModifiedBy,ind.createdtime AS indCreatedTime,ind.lastmodifiedtime AS indModifiedTime,ind.modified_total_attendance AS modifiedTotalAttendance,"+
            "attn.id AS attendanceId,attn.attendance_summary_id AS attnSummaryId,attn.date_of_attendance AS AttnDate,attn.attendance_value AS attendance,attn.additionaldetails AS attnAddlDetails,attn.createdby AS attnCreatedBy,attn.lastmodifiedby AS attnModifiedBy,attn.createdtime AS attnCreatedTime,attn.lastmodifiedtime AS attnModifiedTime "+
            "FROM " + SCHEMA_REPLACE_STRING + ".eg_wms_muster_roll AS muster " +
            "LEFT JOIN " +
            SCHEMA_REPLACE_STRING + ".eg_wms_attendance_summary AS ind " +
            "ON (muster.id=ind.muster_roll_id) " +
            "LEFT JOIN " +
            SCHEMA_REPLACE_STRING + ".eg_wms_attendance_entries AS attn " +
            "ON (attn.attendance_summary_id=ind.id) ";

    private static final String MUSTER_ROLL_COUNT_QUERY = "SELECT distinct(muster.id) " +
            "FROM  "+ SCHEMA_REPLACE_STRING + ".eg_wms_muster_roll AS muster ";

    private static final String PAGINATION_WRAPPER = "SELECT * FROM " +
            "(SELECT *, DENSE_RANK() OVER (ORDER BY {sortBy} {orderBy}) offset_ FROM " +
            "({})" +
            " result) result_offset " +
            "WHERE offset_ > ? AND offset_ <= ?";

    private static final String COUNT_WRAPPER = " SELECT COUNT(*) FROM ({INTERNAL_QUERY}) AS count ";

    private static final String DEFAULT_SORT_COLUMN = "createdtime";

    // Columns of the muster roll result set that a caller may sort on (lower case).
    // Any other sortBy value falls back to the default sort column.
    private static final Set<String> SORTABLE_COLUMNS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "id", "tenant_id", "musterroll_number", "attendance_register_id", "status", "musterroll_status",
            "start_date", "end_date", "billing_period_id", "reference_id", "service_code",
            "createdtime", "lastmodifiedtime")));

    @Autowired
    public MusterRollQueryBuilder(MusterRollServiceUtil musterRollServiceUtil) {
        this.musterRollServiceUtil = musterRollServiceUtil;
    }


    public String getMusterSearchQuery(MusterRollSearchCriteria searchCriteria, List<Object> preparedStmtList, List<String> registerIds, boolean isCountRequired) {
        StringBuilder queryBuilder = prepareSearchQuery(searchCriteria, preparedStmtList, registerIds, isCountRequired);

        //if the search is only based on tenantId and also registerIds is not part of search, add limit and offset at query level
        //tenant id based search by JE or ME
        if ((registerIds == null || registerIds.isEmpty()) && musterRollServiceUtil.isTenantBasedSearch(searchCriteria) && Boolean.FALSE.equals(isCountRequired)) {
            return addLimitAndOffset(queryBuilder, searchCriteria, preparedStmtList);
        }

        return queryBuilder.toString();
    }
    private StringBuilder prepareSearchQuery(MusterRollSearchCriteria searchCriteria, List<Object> preparedStmtList, List<String> registerIds, boolean isCountRequired) {
        StringBuilder queryBuilder = new StringBuilder(FETCH_MUSTER_ROLL_QUERY);

        if (isCountRequired) {
            queryBuilder = new StringBuilder(MUSTER_ROLL_COUNT_QUERY);
        }
        List<String> ids = searchCriteria.getIds();
        if (ids != null && !ids.isEmpty()) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.id IN (").append(createQuery(ids)).append(")");
            addToPreparedStatement(preparedStmtList, ids);
        }

        if (StringUtils.isNotBlank(searchCriteria.getTenantId())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.tenant_id LIKE ? ");
            preparedStmtList.add(searchCriteria.getTenantId()+"%");
        }

        if (StringUtils.isNotBlank(searchCriteria.getMusterRollNumber())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.musterroll_number=? ");
            preparedStmtList.add(searchCriteria.getMusterRollNumber());
        }

        if (StringUtils.isNotBlank(searchCriteria.getRegisterId())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.attendance_register_id=? ");
            preparedStmtList.add(searchCriteria.getRegisterId());
        } else if (searchCriteria.getRegisterIds() != null && !searchCriteria.getRegisterIds().isEmpty()) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.attendance_register_id IN (").append(createQuery(searchCriteria.getRegisterIds())).append(")");
            addToPreparedStatement(preparedStmtList, searchCriteria.getRegisterIds());
        } else if (registerIds != null && !registerIds.isEmpty()) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.attendance_register_id IN (").append(createQuery(registerIds)).append(")");
            addToPreparedStatement(preparedStmtList, registerIds);
        }

        if (searchCriteria.getFromDate() != null) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.start_date>=? ");
            preparedStmtList.add(searchCriteria.getFromDate());
        }

        if (searchCriteria.getToDate() != null) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.end_date<=? ");
            preparedStmtList.add(searchCriteria.getToDate());
        }

        if (searchCriteria.getReferenceId() != null) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.reference_id=? ");
            preparedStmtList.add(searchCriteria.getReferenceId());
        }

        if (searchCriteria.getServiceCode() != null) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.service_code=? ");
            preparedStmtList.add(searchCriteria.getServiceCode());
        }

        if (searchCriteria.getStatus() != null && StringUtils.isNotBlank(searchCriteria.getStatus().toString())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.status=? ");
            preparedStmtList.add(searchCriteria.getStatus().toString());
        }

        if (StringUtils.isNotBlank(searchCriteria.getMusterRollStatus())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.musterroll_status=? ");
            preparedStmtList.add(searchCriteria.getMusterRollStatus());
        }

        // V2 Intermediate Billing: Filter by billing period ID
        if (StringUtils.isNotBlank(searchCriteria.getBillingPeriodId())) {
            addClauseIfRequired(preparedStmtList, queryBuilder);
            queryBuilder.append(" muster.billing_period_id=? ");
            preparedStmtList.add(searchCriteria.getBillingPeriodId());
        }

        return queryBuilder;
    }


    private static void addClauseIfRequired(List<Object> values, StringBuilder queryString) {
        if (values.isEmpty())
            queryString.append(" WHERE ");
        else {
            queryString.append(" AND");
        }
    }

    private String createQuery(Collection<String> ids) {
        StringBuilder builder = new StringBuilder();
        int length = ids.size();
        for (int i = 0; i < length; i++) {
            builder.append(" ? ");
            if (i != length - 1) builder.append(",");
        }
        return builder.toString();
    }

    private void addToPreparedStatement(List<Object> preparedStmtList, Collection<String> ids) {
        preparedStmtList.addAll(ids);
    }

    private String addLimitAndOffset(StringBuilder queryBuilder, MusterRollSearchCriteria criteria, List<Object> preparedStmtList) {
        String paginatedQuery = addOrderByClause(criteria.getSortBy(), criteria.getOrder());
        String finalQuery = paginatedQuery.replace("{}", queryBuilder.toString());
        preparedStmtList.add(criteria.getOffset());
        preparedStmtList.add(criteria.getLimit() + criteria.getOffset());

        return finalQuery;
    }

    private String addOrderByClause(String sortBy, Pagination.OrderEnum order) {

        String paginationWrapper = PAGINATION_WRAPPER;

        String sortColumn = sortBy == null ? "" : sortBy.trim().toLowerCase(Locale.ROOT);
        if (!SORTABLE_COLUMNS.contains(sortColumn)) {
            if (!sortColumn.isEmpty()) {
                // Line breaks are stripped so a caller-supplied value cannot forge log entries.
                log.warn("Unsupported sortBy '{}' in muster roll search, sorting by {} instead",
                        sortColumn.replaceAll("[\\r\\n]", "_"), DEFAULT_SORT_COLUMN);
            }
            sortColumn = DEFAULT_SORT_COLUMN;
        }
        paginationWrapper=paginationWrapper.replace("{sortBy}", sortColumn);

        if (order != null && Pagination.OrderEnum.fromValue(order.toString()) != null) {
            paginationWrapper=paginationWrapper.replace("{orderBy}", order.name());
        }
        else{
            paginationWrapper=paginationWrapper.replace("{orderBy}", Pagination.OrderEnum.DESC.name());
        }

        return paginationWrapper;
    }

    public String getSearchCountQueryString(MusterRollSearchCriteria criteria, List<Object> preparedStmtList, List<String> registerIds) {
        String query = getMusterSearchQuery(criteria, preparedStmtList, registerIds, true);
        if (query != null)
            return COUNT_WRAPPER.replace("{INTERNAL_QUERY}", query);
        else
            return query;
    }
}
