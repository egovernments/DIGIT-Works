package org.egov.digit.expense.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.digit.expense.config.Configuration;
import org.egov.digit.expense.repository.ServiceRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Supplies the per-tenant format patterns for a BANK payee's account, bank code and beneficiary code,
 * read from the admin-console user schema in MDMS V2 — the same record worker-registry and the console
 * upload validate against — so payment verification accepts exactly what registration accepted.
 * Falls back to the built-in patterns when MDMS cannot answer.
 */
@Slf4j
@Component
public class PaymentFieldPatternUtil {

    static final String BANK_ACCOUNT_FIELD = "HCM_ADMIN_CONSOLE_USER_BANK_ACCOUNT";
    static final String BANK_CODE_FIELD = "HCM_ADMIN_CONSOLE_USER_BANK_CODE";
    static final String BENEFICIARY_CODE_FIELD = "HCM_ADMIN_CONSOLE_USER_BENEFICIARY_CODE";

    public static final PaymentFieldPatterns DEFAULT_PATTERNS = new PaymentFieldPatterns(
            Pattern.compile("^[0-9]{10}$"),
            Pattern.compile("^$|^[0-9]{3}$|^[0-9]{9}$"),
            Pattern.compile("^[A-Za-z0-9]{1,35}$"));

    public record PaymentFieldPatterns(Pattern bankAccount, Pattern bankCode, Pattern beneficiaryCode) {
    }

    private record CachedPatterns(PaymentFieldPatterns patterns, long expiresAtMillis) {
    }

    private final Configuration config;
    private final ServiceRequestRepository serviceRequestRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Map<String, CachedPatterns> cache = new ConcurrentHashMap<>();

    @Autowired
    public PaymentFieldPatternUtil(Configuration config, ServiceRequestRepository serviceRequestRepository,
                                   ObjectMapper objectMapper) {
        this(config, serviceRequestRepository, objectMapper, Clock.systemUTC());
    }

    PaymentFieldPatternUtil(Configuration config, ServiceRequestRepository serviceRequestRepository,
                            ObjectMapper objectMapper, Clock clock) {
        this.config = config;
        this.serviceRequestRepository = serviceRequestRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Returns the tenant's patterns, cached for the configured TTL. A failed or empty MDMS answer is not
     * cached, so the defaults are used only until MDMS answers again.
     */
    public PaymentFieldPatterns getPatterns(String tenantId, RequestInfo requestInfo) {
        if (!StringUtils.hasText(tenantId)) return DEFAULT_PATTERNS;

        long now = clock.millis();
        CachedPatterns cached = cache.get(tenantId);
        if (cached != null && cached.expiresAtMillis() > now) return cached.patterns();

        Optional<PaymentFieldPatterns> loaded = loadFromMdms(tenantId, requestInfo);
        if (loaded.isEmpty()) return DEFAULT_PATTERNS;

        Long ttlSeconds = config.getPaymentFieldCacheTtlSeconds();
        long ttlMillis = ttlSeconds == null ? 0L : Math.max(0L, ttlSeconds) * 1000L;
        cache.put(tenantId, new CachedPatterns(loaded.get(), now + ttlMillis));
        return loaded.get();
    }

    private Optional<PaymentFieldPatterns> loadFromMdms(String tenantId, RequestInfo requestInfo) {
        try {
            StringBuilder url = new StringBuilder()
                    .append(config.getMdmsV2Host())
                    .append(config.getMdmsV2EndPointV2());
            Object response = serviceRequestRepository.fetchResult(url, buildMdmsV2Request(requestInfo, tenantId));

            JsonNode schemaData = objectMapper.valueToTree(response).path("mdms").path(0).path("data");
            if (schemaData.isMissingNode() || schemaData.isNull()) {
                log.warn("PaymentFieldPatternUtil: MDMS schema {} not found for tenantId={}; using default patterns",
                        config.getPaymentFieldSchemaName(), tenantId);
                return Optional.empty();
            }
            return Optional.of(extractPatterns(schemaData));
        } catch (Exception e) {
            log.warn("PaymentFieldPatternUtil: could not load patterns from MDMS for tenantId={}; using defaults: {}",
                    tenantId, e.getMessage());
            return Optional.empty();
        }
    }

    private Object buildMdmsV2Request(RequestInfo requestInfo, String tenantId) {
        ObjectNode root = objectMapper.createObjectNode();
        root.putPOJO("RequestInfo", requestInfo);

        ObjectNode criteria = objectMapper.createObjectNode();
        criteria.put("tenantId", tenantId);
        criteria.put("schemaCode", config.getPaymentFieldSchemaCode());

        ArrayNode ids = objectMapper.createArrayNode();
        ids.add(config.getPaymentFieldSchemaName());
        criteria.set("uniqueIdentifiers", ids);
        criteria.put("limit", 1);
        criteria.put("offset", 0);

        root.set("MdmsCriteria", criteria);
        return root;
    }

    /** Reads the three field patterns from the schema data; a field without a usable pattern keeps its default. */
    static PaymentFieldPatterns extractPatterns(JsonNode schemaData) {
        return new PaymentFieldPatterns(
                toPattern(schemaData, BANK_ACCOUNT_FIELD, DEFAULT_PATTERNS.bankAccount()),
                toPattern(schemaData, BANK_CODE_FIELD, DEFAULT_PATTERNS.bankCode()),
                toPattern(schemaData, BENEFICIARY_CODE_FIELD, DEFAULT_PATTERNS.beneficiaryCode()));
    }

    private static Pattern toPattern(JsonNode schemaData, String fieldName, Pattern fallback) {
        JsonNode property = findProperty(schemaData, fieldName);
        String pattern = property == null ? null : property.path("pattern").asText(null);
        if (!StringUtils.hasText(pattern)) {
            log.warn("PaymentFieldPatternUtil: no MDMS pattern for {}; using the default pattern", fieldName);
            return fallback;
        }
        try {
            return Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            log.warn("PaymentFieldPatternUtil: invalid MDMS pattern for {}; using the default pattern", fieldName);
            return fallback;
        }
    }

    private static JsonNode findProperty(JsonNode schemaData, String fieldName) {
        Iterator<JsonNode> groups = schemaData.path("properties").elements();
        while (groups.hasNext()) {
            JsonNode group = groups.next();
            if (!group.isArray()) continue;
            for (JsonNode property : group) {
                if (fieldName.equals(property.path("name").asText(null))) return property;
            }
        }
        return null;
    }
}
