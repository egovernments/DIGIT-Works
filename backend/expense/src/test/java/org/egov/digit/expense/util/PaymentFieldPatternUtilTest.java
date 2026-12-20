package org.egov.digit.expense.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.common.contract.request.RequestInfo;
import org.egov.digit.expense.config.Configuration;
import org.egov.digit.expense.repository.ServiceRequestRepository;
import org.egov.digit.expense.util.PaymentFieldPatternUtil.PaymentFieldPatterns;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentFieldPatternUtilTest {

    private static final RequestInfo REQUEST_INFO = RequestInfo.builder().build();

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ServiceRequestRepository repository;
    private AtomicLong nowMillis;
    private PaymentFieldPatternUtil util;

    @BeforeEach
    void setUp() {
        repository = mock(ServiceRequestRepository.class);
        Configuration config = new Configuration();
        config.setMdmsV2Host("http://mdms-v2:8080/");
        config.setMdmsV2EndPointV2("egov-mdms-service/v2/_search");
        config.setPaymentFieldSchemaCode("HCM-ADMIN-CONSOLE.schemas");
        config.setPaymentFieldSchemaName("user-microplan-ingestion");
        config.setPaymentFieldCacheTtlSeconds(300L);
        nowMillis = new AtomicLong(1_000_000L);
        Clock clock = new Clock() {
            public ZoneOffset getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return Instant.ofEpochMilli(nowMillis.get()); }
        };
        util = new PaymentFieldPatternUtil(config, repository, objectMapper, clock);
    }

    private static Map<String, Object> mdmsResponse(String bankAccountPattern) {
        Map<String, Object> bankAccount = new HashMap<>();
        bankAccount.put("name", "HCM_ADMIN_CONSOLE_USER_BANK_ACCOUNT");
        bankAccount.put("pattern", bankAccountPattern);
        Map<String, Object> data = Map.of(
                "properties", Map.of(
                        "enumProperties", List.of(Map.of("name", "HCM_ADMIN_CONSOLE_USER_PAYMENT_PROVIDER")),
                        "stringProperties", List.of(
                                bankAccount,
                                Map.of("name", "HCM_ADMIN_CONSOLE_USER_BANK_CODE", "pattern", "^[0-9]{5}$"),
                                Map.of("name", "HCM_ADMIN_CONSOLE_USER_BENEFICIARY_CODE", "pattern", "^[A-Z]{2}[0-9]+$"))));
        return Map.of("mdms", List.of(Map.of("data", data)));
    }

    @Test
    void readsTenantPatternsFromMdms() {
        when(repository.fetchResult(any(), any())).thenReturn(mdmsResponse("^[0-9]{9}$"));

        PaymentFieldPatterns patterns = util.getPatterns("mz", REQUEST_INFO);

        assertTrue(patterns.bankAccount().matcher("123456789").matches());
        assertFalse(patterns.bankAccount().matcher("1234567890").matches());
        assertTrue(patterns.bankCode().matcher("12345").matches());
        assertTrue(patterns.beneficiaryCode().matcher("AB12").matches());
    }

    @Test
    void searchesTheConfiguredRecordForTheTenant() {
        when(repository.fetchResult(any(), any())).thenReturn(mdmsResponse("^[0-9]{9}$"));

        util.getPatterns("mz", REQUEST_INFO);

        ArgumentCaptor<StringBuilder> url = ArgumentCaptor.forClass(StringBuilder.class);
        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        verify(repository).fetchResult(url.capture(), body.capture());
        assertEquals("http://mdms-v2:8080/egov-mdms-service/v2/_search", url.getValue().toString());
        JsonNode criteria = objectMapper.valueToTree(body.getValue()).path("MdmsCriteria");
        assertEquals("mz", criteria.path("tenantId").asText());
        assertEquals("HCM-ADMIN-CONSOLE.schemas", criteria.path("schemaCode").asText());
        assertEquals("user-microplan-ingestion", criteria.path("uniqueIdentifiers").path(0).asText());
    }

    @Test
    void usesDefaultForInvalidPattern() {
        when(repository.fetchResult(any(), any())).thenReturn(mdmsResponse("^[0-9{9}$"));

        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS.bankAccount(), util.getPatterns("mz", REQUEST_INFO).bankAccount());
    }

    @Test
    void usesDefaultForMissingPattern() {
        when(repository.fetchResult(any(), any())).thenReturn(mdmsResponse(null));

        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS.bankAccount(), util.getPatterns("mz", REQUEST_INFO).bankAccount());
    }

    @Test
    void cachesPerTenantUntilTtlExpires() {
        when(repository.fetchResult(any(), any())).thenReturn(mdmsResponse("^[0-9]{9}$"));

        util.getPatterns("mz", REQUEST_INFO);
        util.getPatterns("mz", REQUEST_INFO);
        verify(repository, times(1)).fetchResult(any(), any());

        util.getPatterns("ng", REQUEST_INFO);
        verify(repository, times(2)).fetchResult(any(), any());

        nowMillis.addAndGet(301_000L);
        util.getPatterns("mz", REQUEST_INFO);
        verify(repository, times(3)).fetchResult(any(), any());
    }

    @Test
    void fallsBackToDefaultsWithoutCachingWhenMdmsFails() {
        when(repository.fetchResult(any(), any())).thenThrow(new CustomException("SERVICE_REQUEST_ERROR", "down"));

        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS, util.getPatterns("mz", REQUEST_INFO));
        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS, util.getPatterns("mz", REQUEST_INFO));
        verify(repository, times(2)).fetchResult(any(), any());
    }

    @Test
    void fallsBackToDefaultsWhenRecordIsMissing() {
        when(repository.fetchResult(any(), any())).thenReturn(Map.of("mdms", List.of()));

        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS, util.getPatterns("mz", REQUEST_INFO));
    }

    @Test
    void usesDefaultsWithoutCallingMdmsForBlankTenant() {
        assertSame(PaymentFieldPatternUtil.DEFAULT_PATTERNS, util.getPatterns(null, REQUEST_INFO));
        verify(repository, never()).fetchResult(any(), any());
    }
}
