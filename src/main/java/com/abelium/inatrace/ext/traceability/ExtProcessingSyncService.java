package com.abelium.inatrace.ext.traceability;

import com.abelium.ext.entities.ExtProcessingSyncLedger;
import com.abelium.ext.entities.ExtStockOrder;
import com.abelium.inatrace.api.ApiBaseEntity;
import com.abelium.inatrace.api.ApiStatus;
import com.abelium.inatrace.api.errors.ApiException;
import com.abelium.inatrace.components.codebook.measure_unit_type.api.ApiMeasureUnitType;
import com.abelium.inatrace.components.codebook.semiproduct.api.ApiSemiProduct;
import com.abelium.inatrace.components.company.api.ApiCompany;
import com.abelium.inatrace.components.facility.api.ApiFacility;
import com.abelium.inatrace.components.processingaction.api.ApiProcessingAction;
import com.abelium.inatrace.components.processingorder.ProcessingOrderService;
import com.abelium.inatrace.components.processingorder.api.ApiProcessingOrder;
import com.abelium.inatrace.components.stockorder.api.ApiStockOrder;
import com.abelium.inatrace.components.transaction.api.ApiTransaction;
import com.abelium.inatrace.db.entities.codebook.MeasureUnitType;
import com.abelium.inatrace.db.entities.codebook.SemiProduct;
import com.abelium.inatrace.db.entities.codebook.SemiProductTranslation;
import com.abelium.inatrace.db.entities.company.Company;
import com.abelium.inatrace.db.entities.processingaction.ProcessingAction;
import com.abelium.inatrace.db.entities.processingaction.ProcessingActionFacility;
import com.abelium.inatrace.db.entities.processingaction.ProcessingActionOutputSemiProduct;
import com.abelium.inatrace.db.entities.stockorder.StockOrder;
import com.abelium.inatrace.db.entities.stockorder.enums.OrderType;
import com.abelium.inatrace.db.entities.stockorder.enums.TransactionStatus;
import com.abelium.inatrace.db.entities.value_chain.ValueChain;
import com.abelium.inatrace.db.entities.value_chain.ValueChainSemiProduct;
import com.abelium.inatrace.ext.config.ExtBaseService;
import com.abelium.inatrace.security.service.CustomUserDetails;
import com.abelium.inatrace.security.utils.PermissionsUtil;
import com.abelium.inatrace.types.Language;
import jakarta.transaction.Transactional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Idempotent REST contract replacing direct SQL inserts into {@code public.processingorder},
 * {@code transaction}, {@code stockorder}, and {@code semiproduct} from external industrial
 * microservices (e.g. {@code ms-shrimp}).
 */
@Service
@Profile("ext")
public class ExtProcessingSyncService extends ExtBaseService {

    private final ProcessingOrderService processingOrderService;

    public ExtProcessingSyncService(ProcessingOrderService processingOrderService) {
        this.processingOrderService = processingOrderService;
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtProcessingSyncResponse syncProcessingOrder(String idempotencyKey,
                                                            ApiProcessingOrder payload,
                                                            CustomUserDetails user,
                                                            Language language) throws ApiException {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Idempotency-Key header (1..128 chars) is required");
        }
        if (payload == null || payload.getProcessingAction() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "processingAction (id or prefix) is required");
        }

        ProcessingAction action = resolveProcessingAction(payload, user);
        Long companyId = action.getCompany().getId();

        ExtProcessingSyncLedger existing = em.find(ExtProcessingSyncLedger.class, idempotencyKey.trim());
        if (existing != null) {
            if (!companyId.equals(existing.getCompanyId())) {
                throw new ApiException(ApiStatus.CONFLICT,
                        "Idempotency-Key belongs to another tenant organization");
            }
            return new ApiExtProcessingSyncResponse(existing.getIdempotencyKey(), existing.getProcessingOrderId(), true);
        }

        hydrateProcessingOrderDefaults(payload, action, user);

        ApiBaseEntity created = processingOrderService.createOrUpdateProcessingOrder(payload, user, language);
        ExtProcessingSyncLedger ledger = new ExtProcessingSyncLedger();
        ledger.setIdempotencyKey(idempotencyKey.trim());
        ledger.setCompanyId(companyId);
        ledger.setProcessingOrderId(created.getId());
        ledger.setCreatedAt(Instant.now());
        em.persist(ledger);
        em.flush();

        return new ApiExtProcessingSyncResponse(ledger.getIdempotencyKey(), created.getId(), false);
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtSemiProductSyncResponse syncSemiProduct(ApiExtSemiProductSyncRequest request,
                                                         CustomUserDetails user) throws ApiException {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "Semi-product name is required");
        }
        Company company = resolveAuthorizedCompany(request.getCompanyId(), user);
        String trimmedName = request.getName().trim();
        String description = (request.getDescription() != null && !request.getDescription().isBlank())
                ? request.getDescription().trim()
                : trimmedName;

        List<SemiProduct> existingList = em.createQuery(
                        "SELECT sp FROM SemiProduct sp WHERE LOWER(sp.name) = LOWER(:name) ORDER BY sp.id ASC",
                        SemiProduct.class)
                .setParameter("name", trimmedName)
                .getResultList();

        boolean created = false;
        SemiProduct semiProduct;
        if (!existingList.isEmpty()) {
            semiProduct = existingList.get(0);
        } else {
            MeasureUnitType unit = resolveMeasureUnit(request.getUnitCode());
            semiProduct = new SemiProduct();
            semiProduct.setName(trimmedName);
            semiProduct.setDescription(description);
            semiProduct.setMeasurementUnitType(unit);
            semiProduct.setBuyable(Boolean.FALSE);
            semiProduct.setSKU(Boolean.FALSE);
            semiProduct.setSKUEndCustomer(Boolean.FALSE);
            em.persist(semiProduct);

            for (Language lang : new Language[]{ Language.ES, Language.EN }) {
                SemiProductTranslation tr = new SemiProductTranslation();
                tr.setSemiProduct(semiProduct);
                tr.setLanguage(lang);
                tr.setName(trimmedName);
                tr.setDescription(description);
                semiProduct.getSemiProductTranslations().add(tr);
                em.persist(tr);
            }
            created = true;
        }

        // Link to value chains associated with the company's products (or all active value chains if global)
        List<ValueChain> companyValueChains = em.createQuery(
                        "SELECT DISTINCT p.valueChain FROM ProductCompany pc JOIN pc.product p WHERE pc.company.id = :cid",
                        ValueChain.class)
                .setParameter("cid", company.getId())
                .getResultList();
        if (companyValueChains.isEmpty()) {
            companyValueChains = em.createQuery("SELECT vc FROM ValueChain vc", ValueChain.class).getResultList();
        }
        for (ValueChain vc : companyValueChains) {
            Long linkCount = em.createQuery(
                            "SELECT COUNT(vcsp) FROM ValueChainSemiProduct vcsp WHERE vcsp.valueChain.id = :vcId AND vcsp.semiProduct.id = :spId",
                            Long.class)
                    .setParameter("vcId", vc.getId())
                    .setParameter("spId", semiProduct.getId())
                    .getSingleResult();
            if (linkCount == 0L) {
                ValueChainSemiProduct vcsp = new ValueChainSemiProduct(vc, semiProduct);
                em.persist(vcsp);
            }
        }

        boolean linkedToAction = false;
        if (request.getActionPrefix() != null && !request.getActionPrefix().isBlank()) {
            List<ProcessingAction> actions = em.createQuery(
                            "SELECT pa FROM ProcessingAction pa WHERE pa.company.id = :cid AND pa.prefix = :prefix ORDER BY pa.id ASC",
                            ProcessingAction.class)
                    .setParameter("cid", company.getId())
                    .setParameter("prefix", request.getActionPrefix().trim())
                    .getResultList();

            ProcessingAction targetAction = null;
            if (request.getInputSemiProductHint() != null && !request.getInputSemiProductHint().isBlank()) {
                String hint = request.getInputSemiProductHint().trim().toLowerCase();
                targetAction = actions.stream()
                        .filter(pa -> pa.getInputSemiProduct() != null
                                && pa.getInputSemiProduct().getName() != null
                                && pa.getInputSemiProduct().getName().toLowerCase().contains(hint))
                        .findFirst()
                        .orElse(null);
            }
            if (targetAction == null && !actions.isEmpty()) {
                targetAction = actions.get(0);
            }

            if (targetAction != null) {
                Long existingOut = em.createQuery(
                                "SELECT COUNT(o) FROM ProcessingActionOutputSemiProduct o "
                                        + "WHERE o.processingAction.id = :paId AND o.outputSemiProduct.id = :spId",
                                Long.class)
                        .setParameter("paId", targetAction.getId())
                        .setParameter("spId", semiProduct.getId())
                        .getSingleResult();
                if (existingOut == 0L) {
                    ProcessingActionOutputSemiProduct out = new ProcessingActionOutputSemiProduct();
                    out.setProcessingAction(targetAction);
                    out.setOutputSemiProduct(semiProduct);
                    targetAction.getOutputSemiProducts().add(out);
                    em.persist(out);
                }
                linkedToAction = true;
            }
        }

        em.flush();
        return new ApiExtSemiProductSyncResponse(semiProduct.getId(), semiProduct.getName(), created, linkedToAction);
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtStockOrderAdjustResponse adjustProcessingStockOrder(ApiExtStockOrderAdjustRequest request,
                                                                     CustomUserDetails user) throws ApiException {
        if (request == null || request.getInternalLotNumber() == null || request.getInternalLotNumber().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "internalLotNumber is required");
        }
        if (request.getDeltaQuantity() == null) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "deltaQuantity is required");
        }

        Company company = resolveAuthorizedCompany(request.getCompanyId(), user);
        String lotNumber = request.getInternalLotNumber().trim();

        List<StockOrder> matches = em.createQuery(
                        "SELECT so FROM StockOrder so "
                                + "WHERE so.company.id = :cid "
                                + "  AND so.orderType = :orderType "
                                + "  AND so.internalLotNumber = :lotNumber "
                                + "ORDER BY so.id DESC",
                        StockOrder.class)
                .setParameter("cid", company.getId())
                .setParameter("orderType", OrderType.PROCESSING_ORDER)
                .setParameter("lotNumber", lotNumber)
                .getResultList();

        if (matches.isEmpty()) {
            throw new ApiException(ApiStatus.NOT_FOUND,
                    "Processing sub-lot not found in Core for lot number: " + lotNumber);
        }

        StockOrder subLot = matches.get(0);
        BigDecimal currentTotal = subLot.getTotalQuantity() != null ? subLot.getTotalQuantity() : BigDecimal.ZERO;
        BigDecimal currentFulfilled = subLot.getFulfilledQuantity() != null ? subLot.getFulfilledQuantity() : currentTotal;
        BigDecimal currentAvailable = subLot.getAvailableQuantity() != null ? subLot.getAvailableQuantity() : BigDecimal.ZERO;
        BigDecimal delta = request.getDeltaQuantity();

        BigDecimal newTotal = currentTotal.add(delta);
        BigDecimal newFulfilled = currentFulfilled.add(delta);
        BigDecimal newAvailable = currentAvailable.add(delta);
        if (newTotal.compareTo(BigDecimal.ZERO) < 0 || newAvailable.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(ApiStatus.VALIDATION_ERROR,
                    "Adjustment would leave sub-lot " + lotNumber + " with negative quantity ("
                            + newTotal + " total, " + newAvailable + " available)");
        }

        subLot.setTotalQuantity(newTotal);
        subLot.setFulfilledQuantity(newFulfilled.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : newFulfilled);
        subLot.setAvailableQuantity(newAvailable);
        if (request.getAuditNote() != null && !request.getAuditNote().isBlank()) {
            String existingComments = subLot.getComments() != null ? subLot.getComments() : "";
            subLot.setComments(existingComments + request.getAuditNote());
        }
        em.flush();

        return new ApiExtStockOrderAdjustResponse(subLot.getId(), lotNumber, currentTotal, delta, newTotal);
    }

    @Transactional(rollbackOn = ApiException.class)
    public ApiExtStockOrderVoidResponse voidProcessingStockOrders(ApiExtStockOrderVoidRequest request,
                                                                  CustomUserDetails user) throws ApiException {
        if (request == null || request.getLotBase() == null || request.getLotBase().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "lotBase is required");
        }
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "reason is required");
        }

        Company company = resolveAuthorizedCompany(request.getCompanyId(), user);
        String lotBase = request.getLotBase().trim();
        String reason = request.getReason().trim();
        String auditNote = request.getAuditNote();
        Long canceledByUserId = user != null ? user.getUserId() : null;
        Instant now = Instant.now();

        List<StockOrder> subLots = em.createQuery(
                        "SELECT so FROM StockOrder so "
                                + "WHERE so.company.id = :cid "
                                + "  AND so.orderType = :orderType "
                                + "  AND (so.internalLotNumber = :lotBase OR so.internalLotNumber LIKE :lotPattern) "
                                + "ORDER BY so.id ASC",
                        StockOrder.class)
                .setParameter("cid", company.getId())
                .setParameter("orderType", OrderType.PROCESSING_ORDER)
                .setParameter("lotBase", lotBase)
                .setParameter("lotPattern", lotBase + "-%")
                .getResultList();

        List<Long> voidedIds = new ArrayList<>();
        for (StockOrder subLot : subLots) {
            subLot.setTotalQuantity(BigDecimal.ZERO);
            subLot.setFulfilledQuantity(BigDecimal.ZERO);
            subLot.setAvailableQuantity(BigDecimal.ZERO);
            subLot.setAvailable(Boolean.FALSE);
            if (auditNote != null && !auditNote.isBlank()) {
                String existingComments = subLot.getComments() != null ? subLot.getComments() : "";
                subLot.setComments(existingComments + auditNote);
            }

            ExtStockOrder ext = em.find(ExtStockOrder.class, subLot.getId());
            if (ext == null) {
                ext = new ExtStockOrder();
                ext.setStockOrderId(subLot.getId());
                ext.setCanceledAt(now);
                ext.setCancellationReason(reason);
                ext.setCanceledByUserId(canceledByUserId);
                em.persist(ext);
            } else {
                ext.setCanceledAt(now);
                ext.setCancellationReason(reason);
                ext.setCanceledByUserId(canceledByUserId);
            }
            voidedIds.add(subLot.getId());
        }
        em.flush();

        return new ApiExtStockOrderVoidResponse(lotBase, voidedIds.size(), voidedIds);
    }

    private ProcessingAction resolveProcessingAction(ApiProcessingOrder payload, CustomUserDetails user) throws ApiException {
        ApiProcessingAction apiPa = payload.getProcessingAction();
        if (apiPa.getId() != null) {
            return fetchEntity(apiPa.getId(), ProcessingAction.class);
        }
        if (apiPa.getPrefix() == null || apiPa.getPrefix().isBlank()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "processingAction.id or processingAction.prefix is required");
        }

        Long inferredCompanyId = apiPa.getCompany() != null ? apiPa.getCompany().getId() : null;
        if (inferredCompanyId == null && payload.getInputTransactions() != null && !payload.getInputTransactions().isEmpty()) {
            ApiTransaction firstTx = payload.getInputTransactions().get(0);
            if (firstTx.getSourceStockOrder() != null && firstTx.getSourceStockOrder().getId() != null) {
                StockOrder source = fetchEntity(firstTx.getSourceStockOrder().getId(), StockOrder.class);
                inferredCompanyId = source.getCompany().getId();
            }
        }
        Company company = resolveAuthorizedCompany(inferredCompanyId, user);

        List<ProcessingAction> matches = em.createQuery(
                        "SELECT pa FROM ProcessingAction pa WHERE pa.company.id = :cid AND pa.prefix = :prefix ORDER BY pa.id ASC",
                        ProcessingAction.class)
                .setParameter("cid", company.getId())
                .setParameter("prefix", apiPa.getPrefix().trim())
                .getResultList();
        if (matches.isEmpty()) {
            throw new ApiException(ApiStatus.NOT_FOUND,
                    "No ProcessingAction found with prefix '" + apiPa.getPrefix() + "' for company " + company.getId());
        }
        ProcessingAction resolved = matches.get(0);
        apiPa.setId(resolved.getId());
        return resolved;
    }

    private void hydrateProcessingOrderDefaults(ApiProcessingOrder payload,
                                                ProcessingAction action,
                                                CustomUserDetails user) throws ApiException {
        if (payload.getInitiatorUserId() == null && user != null) {
            payload.setInitiatorUserId(user.getUserId());
        }
        if (payload.getProcessingDate() == null) {
            payload.setProcessingDate(LocalDate.now());
        }

        Long companyId = action.getCompany().getId();
        if (payload.getInputTransactions() != null) {
            for (ApiTransaction tx : payload.getInputTransactions()) {
                if (tx.getSourceStockOrder() != null && tx.getSourceStockOrder().getId() != null) {
                    StockOrder src = fetchEntity(tx.getSourceStockOrder().getId(), StockOrder.class);
                    ApiStockOrder apiSrc = tx.getSourceStockOrder();
                    if (apiSrc.getOrderType() == null) {
                        apiSrc.setOrderType(src.getOrderType());
                    }
                    if (apiSrc.getTotalQuantity() == null) {
                        apiSrc.setTotalQuantity(src.getTotalQuantity());
                    }
                    if (apiSrc.getFulfilledQuantity() == null) {
                        apiSrc.setFulfilledQuantity(src.getFulfilledQuantity());
                    }
                    if (tx.getCompany() == null) {
                        ApiCompany cb = new ApiCompany();
                        cb.setId(src.getCompany().getId());
                        tx.setCompany(cb);
                    }
                    if (tx.getSemiProduct() == null && src.getSemiProduct() != null) {
                        ApiSemiProduct asp = new ApiSemiProduct();
                        asp.setId(src.getSemiProduct().getId());
                        tx.setSemiProduct(asp);
                    }
                    if (tx.getInputMeasureUnitType() == null && src.getMeasurementUnitType() != null) {
                        ApiMeasureUnitType amu = new ApiMeasureUnitType();
                        amu.setId(src.getMeasurementUnitType().getId());
                        tx.setInputMeasureUnitType(amu);
                    }
                }
                if (tx.getStatus() == null) {
                    tx.setStatus(TransactionStatus.EXECUTED);
                }
                if (tx.getOutputQuantity() == null && tx.getInputQuantity() != null) {
                    tx.setOutputQuantity(tx.getInputQuantity());
                }
                if (tx.getInputQuantity() == null && tx.getOutputQuantity() != null) {
                    tx.setInputQuantity(tx.getOutputQuantity());
                }
            }
        }

        SemiProduct defaultOutputSp = action.getOutputSemiProducts().stream()
                .map(ProcessingActionOutputSemiProduct::getOutputSemiProduct)
                .findFirst()
                .orElse(action.getInputSemiProduct());
        Long defaultFacilityId = action.getProcessingActionFacilities().stream()
                .map(ProcessingActionFacility::getFacility)
                .filter(f -> f != null && f.getId() != null)
                .map(f -> f.getId())
                .findFirst()
                .orElse(null);

        if (payload.getTargetStockOrders() != null) {
            for (ApiStockOrder target : payload.getTargetStockOrders()) {
                if (target.getOrderType() == null) {
                    target.setOrderType(OrderType.PROCESSING_ORDER);
                }
                if (target.getCompany() == null) {
                    ApiCompany cb = new ApiCompany();
                    cb.setId(companyId);
                    target.setCompany(cb);
                }
                if (target.getFacility() == null && defaultFacilityId != null) {
                    ApiFacility af = new ApiFacility();
                    af.setId(defaultFacilityId);
                    target.setFacility(af);
                }
                if (target.getSemiProduct() == null && target.getFinalProduct() == null && defaultOutputSp != null) {
                    ApiSemiProduct asp = new ApiSemiProduct();
                    asp.setId(defaultOutputSp.getId());
                    target.setSemiProduct(asp);
                }
                if (target.getFulfilledQuantity() == null && target.getTotalQuantity() != null) {
                    target.setFulfilledQuantity(target.getTotalQuantity());
                }
                if (target.getAvailableQuantity() == null && target.getTotalQuantity() != null) {
                    target.setAvailableQuantity(target.getTotalQuantity());
                }
                if (target.getProductionDate() == null) {
                    target.setProductionDate(payload.getProcessingDate());
                }
            }
        }
    }

    private Company resolveAuthorizedCompany(Long requestedCompanyId, CustomUserDetails user) throws ApiException {
        if (requestedCompanyId != null) {
            Company c = fetchEntity(requestedCompanyId, Company.class);
            PermissionsUtil.checkUserIfCompanyEnrolled(c.getUsers().stream().toList(), user);
            return c;
        }
        if (user == null) {
            throw new ApiException(ApiStatus.UNAUTHORIZED, "Authentication required");
        }
        List<Company> enrolled = em.createQuery(
                        "SELECT cu.company FROM CompanyUser cu WHERE cu.user.id = :uid ORDER BY cu.company.id ASC",
                        Company.class)
                .setParameter("uid", user.getUserId())
                .getResultList();
        if (enrolled.isEmpty()) {
            throw new ApiException(ApiStatus.INVALID_REQUEST, "companyId is required when user has no enrolled company");
        }
        return enrolled.get(0);
    }

    private MeasureUnitType resolveMeasureUnit(String unitCode) throws ApiException {
        if (unitCode != null && !unitCode.isBlank()) {
            List<MeasureUnitType> byCode = em.createQuery(
                            "SELECT m FROM MeasureUnitType m WHERE UPPER(m.code) = UPPER(:code) ORDER BY m.id ASC",
                            MeasureUnitType.class)
                    .setParameter("code", unitCode.trim())
                    .getResultList();
            if (!byCode.isEmpty()) {
                return byCode.get(0);
            }
        }
        List<MeasureUnitType> fallback = em.createQuery(
                        "SELECT m FROM MeasureUnitType m ORDER BY m.id ASC",
                        MeasureUnitType.class)
                .setMaxResults(1)
                .getResultList();
        if (fallback.isEmpty()) {
            throw new ApiException(ApiStatus.NOT_FOUND, "No MeasureUnitType available in database");
        }
        return fallback.get(0);
    }
}
