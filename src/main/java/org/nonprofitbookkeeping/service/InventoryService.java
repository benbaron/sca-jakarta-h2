package org.nonprofitbookkeeping.service;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.nonprofitbookkeeping.model.Account;
import org.nonprofitbookkeeping.model.AccountClassification;
import org.nonprofitbookkeeping.model.AccountSubtype;
import org.nonprofitbookkeeping.model.AccountType;
import org.nonprofitbookkeeping.model.AuditEvent;
import org.nonprofitbookkeeping.model.Company;
import org.nonprofitbookkeeping.model.Fund;
import org.nonprofitbookkeeping.model.InventoryItem;
import org.nonprofitbookkeeping.model.InventoryMovement;
import org.nonprofitbookkeeping.model.Activity;
import org.nonprofitbookkeeping.model.BudgetCategory;
import org.nonprofitbookkeeping.model.TxnSplit;
import org.nonprofitbookkeeping.model.Txn;
import org.nonprofitbookkeeping.persistence.Jpa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/** Application service for H2-backed inventory items and movement history. */
@ApplicationScoped
public class InventoryService
{
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);

    private final Jpa jpa;
    private final TransactionEntryService transactionEntryService;
    private final TransactionCorrectionService transactionCorrectionService;
    private final Supplier<String> companyCodeSupplier;
    private final AuthorizationGuard authorizationGuard;
    private final Supplier<UUID> transactionPortableIdSupplier;
    private final Supplier<UUID> movementPortableIdSupplier;
    private final MovementWriteHook movementWriteHook;

    @FunctionalInterface
    interface MovementWriteHook
    {
        void afterTransactionPersisted(
                EntityManager em,
                InventoryItem item,
                Txn transaction,
                MovementPreview preview);
    }

    @Inject
    public InventoryService(Jpa jpa)
    {
        this(jpa, new TransactionEntryService(jpa), new TransactionCorrectionService(jpa), () -> "DEFAULT");
    }

    public InventoryService(
            Jpa jpa,
            TransactionEntryService transactionEntryService,
            Supplier<String> companyCodeSupplier)
    {
        this(jpa, transactionEntryService,
                new TransactionCorrectionService(jpa, companyCodeSupplier), companyCodeSupplier);
    }

    public InventoryService(
            Jpa jpa,
            TransactionEntryService transactionEntryService,
            TransactionCorrectionService transactionCorrectionService,
            Supplier<String> companyCodeSupplier)
    {
        this(jpa, transactionEntryService, transactionCorrectionService, companyCodeSupplier, null);
    }

    public InventoryService(
            Jpa jpa,
            TransactionEntryService transactionEntryService,
            TransactionCorrectionService transactionCorrectionService,
            Supplier<String> companyCodeSupplier,
            AuthorizationGuard authorizationGuard)
    {
        this(jpa, transactionEntryService, transactionCorrectionService, companyCodeSupplier,
                UUID::randomUUID, UUID::randomUUID,
                (em, item, transaction, preview) -> { }, authorizationGuard);
    }

    InventoryService(
            Jpa jpa,
            TransactionEntryService transactionEntryService,
            TransactionCorrectionService transactionCorrectionService,
            Supplier<String> companyCodeSupplier,
            Supplier<UUID> transactionPortableIdSupplier,
            Supplier<UUID> movementPortableIdSupplier,
            MovementWriteHook movementWriteHook)
    {
        this(jpa, transactionEntryService, transactionCorrectionService, companyCodeSupplier,
                transactionPortableIdSupplier, movementPortableIdSupplier, movementWriteHook, null);
    }

    private InventoryService(
            Jpa jpa,
            TransactionEntryService transactionEntryService,
            TransactionCorrectionService transactionCorrectionService,
            Supplier<String> companyCodeSupplier,
            Supplier<UUID> transactionPortableIdSupplier,
            Supplier<UUID> movementPortableIdSupplier,
            MovementWriteHook movementWriteHook,
            AuthorizationGuard authorizationGuard)
    {
        this.jpa = Objects.requireNonNull(jpa, "jpa");
        this.transactionEntryService = Objects.requireNonNull(transactionEntryService, "transactionEntryService");
        this.transactionCorrectionService = Objects.requireNonNull(
                transactionCorrectionService, "transactionCorrectionService");
        this.companyCodeSupplier = Objects.requireNonNull(companyCodeSupplier, "companyCodeSupplier");
        this.authorizationGuard = authorizationGuard;
        this.transactionPortableIdSupplier = Objects.requireNonNull(
                transactionPortableIdSupplier, "transactionPortableIdSupplier");
        this.movementPortableIdSupplier = Objects.requireNonNull(
                movementPortableIdSupplier, "movementPortableIdSupplier");
        this.movementWriteHook = Objects.requireNonNull(movementWriteHook, "movementWriteHook");
    }

    public InventoryItemView create(InventoryItemCommand command)
    {
        ServiceAuthorization.require(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "create inventory item");
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                validateCommand(command);
                requireActiveCompanyCommand(command);
                requireInteractiveCreateStatus(command);
                if (scale(command.quantity()).signum() > 0 && scale(command.unitValue()).signum() > 0)
                {
                    throw new IllegalArgumentException(
                            "Create valued inventory at zero quantity, then use Receive Quantity to post its value atomically");
                }
                InventoryItem item = new InventoryItem();
                apply(em, item, command);
                em.persist(item);
                if (item.getQuantity().compareTo(BigDecimal.ZERO) > 0)
                {
                    InventoryMovement movement = movement(item,
                            InventoryMovement.MovementType.RECEIPT,
                            item.getQuantity(),
                            item.getQuantity(),
                            item.getCarryingValue(),
                            item.getCarryingValue(),
                            item.getUnitValue(),
                            item.getAcquisitionDate(),
                            "Initial quantity");
                    em.persist(movement);
                }
                em.getTransaction().commit();
                return load(item.getId());
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    public InventoryItemView update(long itemId, InventoryItemCommand command)
    {
        ServiceAuthorization.require(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "update inventory item");
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                validateCommand(command);
                requireActiveCompanyCommand(command);
                InventoryItem item = em.find(
                        InventoryItem.class, itemId, LockModeType.PESSIMISTIC_WRITE);
                if (item == null)
                {
                    throw new IllegalArgumentException("Inventory item not found: " + itemId);
                }
                if (!normalizeCompanyCode(item.getCompany().getCode())
                        .equals(normalizeCompanyCode(command.companyCode())))
                {
                    throw new IllegalStateException("Inventory item belongs to another company");
                }
                InventoryItem.Status existingStatus = item.getStatus();
                requireInteractiveStatusUnchanged(item, command);
                BigDecimal existingQuantity = scale(item.getQuantity());
                BigDecimal existingCarryingValue = scale(item.getCarryingValue());
                InventoryItem.ValuationMethod existingValuationMethod = item.getValuationMethod();
                if (existingQuantity.signum() > 0
                        && (!Objects.equals(item.getInventoryAccount().getId(), command.inventoryAccountId())
                        || !Objects.equals(item.getFund().getId(), command.fundId())
                        || scale(item.getUnitValue()).compareTo(scale(command.unitValue())) != 0
                        || item.getFinancialTreatment() != normalizedFinancialTreatment(command)))
                {
                    throw new IllegalStateException(
                            "Inventory account, fund, and unit value cannot be changed while quantity is on hand; use governed movements and corrections");
                }
                apply(em, item, command);
                item.setQuantity(existingQuantity);
                item.setCarryingValue(existingCarryingValue);
                item.setValuationMethod(existingValuationMethod);
                item.setStatus(existingStatus);
                item.touchUpdatedAt();
                em.getTransaction().commit();
                return load(itemId);
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    /**
     * Changes one inventory item's lifecycle status without deleting its durable history.
     * Status changes serialize on the same item lock used by governed quantity movements.
     */
    public InventoryItemView changeStatus(
            long itemId,
            InventoryItem.Status targetStatus,
            String actor,
            String reason)
    {
        String normalizedActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "change inventory-item status",
                actor), "actor");
        Objects.requireNonNull(targetStatus, "targetStatus");
        String normalizedReason = requireText(reason, "reason");
        String activeCompany = normalizeCompanyCode(companyCodeSupplier.get());
        try (EntityManager em = jpa.em())
        {
            em.getTransaction().begin();
            try
            {
                CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
                Company company = ownership.requireCompany(em, activeCompany);
                if (!company.isActive())
                {
                    throw new IllegalStateException("Company " + company.getCode() + " is inactive");
                }
                InventoryItem item = em.find(InventoryItem.class, itemId, LockModeType.PESSIMISTIC_WRITE);
                if (item == null)
                {
                    throw new IllegalArgumentException("Inventory item not found: " + itemId);
                }
                ownership.ensureOwnedBy(em, company, item, "Inventory item");
                InventoryItem.Status currentStatus = item.getStatus();
                if (currentStatus == targetStatus)
                {
                    em.getTransaction().commit();
                    return load(itemId);
                }
                if (currentStatus == InventoryItem.Status.DISPOSED)
                {
                    throw new IllegalStateException(
                            "Disposed inventory items are retained terminal history and cannot be reactivated or deactivated");
                }
                if ((targetStatus == InventoryItem.Status.INACTIVE
                        || targetStatus == InventoryItem.Status.DISPOSED)
                        && scale(item.getQuantity()).signum() != 0)
                {
                    throw new IllegalStateException(
                            "Inventory item must have zero quantity before deactivation or disposal; use governed inventory movements first");
                }
                if (targetStatus == InventoryItem.Status.ACTIVE
                        && currentStatus != InventoryItem.Status.INACTIVE)
                {
                    throw new IllegalStateException("Only an inactive inventory item can be reactivated");
                }
                if (targetStatus == InventoryItem.Status.INACTIVE
                        && currentStatus != InventoryItem.Status.ACTIVE)
                {
                    throw new IllegalStateException("Only an active inventory item can be deactivated");
                }

                item.setStatus(targetStatus);
                item.touchUpdatedAt();
                em.persist(inventoryStatusAudit(
                        company, normalizedActor, item, currentStatus, targetStatus, normalizedReason));
                em.flush();
                em.getTransaction().commit();
                return load(itemId);
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    public InventoryItemView load(long itemId)
    {
        try (EntityManager em = jpa.em())
        {
            InventoryItem item = em.createQuery("""
                    select i from InventoryItem i
                    join fetch i.company
                    join fetch i.inventoryAccount
                    join fetch i.fund
                    where i.id = :id
                    """, InventoryItem.class)
                    .setParameter("id", itemId)
                    .getSingleResult();
            return toView(item);
        }
    }

    public List<InventoryItemView> listItems(String companyCode)
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("""
                    select i from InventoryItem i
                    join fetch i.company c
                    join fetch i.inventoryAccount
                    join fetch i.fund
                    where c.code = :companyCode
                    order by i.name, i.id
                    """, InventoryItem.class)
                    .setParameter("companyCode", normalizeCompanyCode(companyCode))
                    .getResultList()
                    .stream()
                    .map(InventoryService::toView)
                    .toList();
        }
    }

    /** Builds a frozen, non-mutating preview for explicit movement confirmation. */
    public MovementPreview previewMovement(long itemId, InventoryMovementCommand command)
    {
        validateMovement(command);
        try (EntityManager em = jpa.em())
        {
            Company company = new CompanyOwnershipService(jpa).requireCompany(
                    em, normalizeCompanyCode(companyCodeSupplier.get()));
            InventoryItem item = require(em, InventoryItem.class, itemId, "Inventory item");
            return buildPreview(
                    em,
                    company,
                    item,
                    command,
                    requirePortableId(transactionPortableIdSupplier.get(),
                            "Inventory transaction portable identity"),
                    requirePortableId(movementPortableIdSupplier.get(),
                            "Inventory movement portable identity"));
        }
    }

    /** Commits the frozen preview, canonical transaction, movement, quantity, and audit atomically. */
    public InventoryMovementView recordMovement(MovementPreview preview, String actor)
    {
        String normalizedActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "record inventory movement",
                actor), "actor");
        Objects.requireNonNull(preview, "preview");
        String activeCompany = normalizeCompanyCode(companyCodeSupplier.get());
        if (!activeCompany.equals(preview.companyCode()))
        {
            throw new IllegalStateException(
                    "Active company changed after inventory movement preview; reopen the preview");
        }

        try (EntityManager em = jpa.em())
        {
            InventoryMovement existing = movementByPortableId(em, preview.movementPortableId());
            if (existing != null)
            {
                boolean sameTransaction = preview.financial()
                        ? existing.getTransaction() != null
                        && preview.transactionPortableId().equals(existing.getTransaction().getPortableId())
                        : existing.getTransaction() == null;
                if (!preview.companyCode().equals(existing.getInventoryItem().getCompany().getCode())
                        || !preview.inventoryItemId().equals(existing.getInventoryItem().getId())
                        || preview.movementType() != existing.getMovementType()
                        || !preview.movementDate().equals(existing.getMovementDate())
                        || preview.quantityChange().compareTo(scale(existing.getQuantityChange())) != 0
                        || preview.quantityAfter().compareTo(scale(existing.getResultingQuantity())) != 0
                        || preview.valueChange().compareTo(scale(existing.getValueChange())) != 0
                        || preview.carryingValueAfter().compareTo(scale(existing.getResultingCarryingValue())) != 0
                        || !sameTransaction
                        || !sameMovementTags(em, existing, preview))
                {
                    throw new IllegalStateException(
                            "Inventory movement portable identity is already used by a different operation");
                }
                return toMovementView(em, existing);
            }

            em.getTransaction().begin();
            try
            {
                CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
                Company company = ownership.requireCompany(em, activeCompany);
                InventoryItem item = em.find(
                        InventoryItem.class, preview.inventoryItemId(), LockModeType.PESSIMISTIC_WRITE);
                if (item == null)
                {
                    throw new IllegalArgumentException("Inventory item not found: " + preview.inventoryItemId());
                }
                MovementPreview refreshed = buildPreview(
                        em,
                        company,
                        item,
                        preview.command(),
                        preview.transactionPortableId(),
                        preview.movementPortableId());
                if (!preview.equals(refreshed))
                {
                    throw new IllegalStateException(
                            "Inventory quantity, value, accounts, Fund, Event, Budget, or company changed after preview; reopen the preview");
                }
                validatePortableIdentityAvailability(em, preview);

                Txn transaction = null;
                if (preview.financial())
                {
                    transaction = transactionEntryService.enter(
                            em,
                            company,
                            Objects.requireNonNull(preview.transactionCommand(), "transactionCommand"),
                            preview.transactionPortableId(),
                            normalizedActor,
                            "Governed inventory " + preview.movementType().name().toLowerCase());
                }
                movementWriteHook.afterTransactionPersisted(em, item, transaction, preview);

                item.setQuantity(preview.quantityAfter());
                item.setCarryingValue(preview.carryingValueAfter());
                item.setUnitValue(preview.averageUnitValueAfter());
                item.touchUpdatedAt();
                InventoryMovement movement = movement(
                        item,
                        preview.movementType(),
                        preview.quantityChange(),
                        preview.quantityAfter(),
                        preview.valueChange(),
                        preview.carryingValueAfter(),
                        preview.unitValue(),
                        preview.movementDate(),
                        preview.notes());
                movement.initializePortableIdentity(preview.movementPortableId());
                movement.setTransaction(transaction);
                em.persist(movement);
                em.flush();
                em.persist(inventoryAudit(company, normalizedActor, item, movement, preview));
                em.flush();

                InventoryMovementView result = toMovementView(em, movement);
                em.getTransaction().commit();
                return result;
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    /** Compatibility entry point; governed callers should retain and confirm the returned preview. */
    public InventoryMovementView recordMovement(long itemId, InventoryMovementCommand command)
    {
        ServiceAuthorization.require(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "record inventory movement");
        return recordMovement(previewMovement(itemId, command), "system");
    }

    /** Builds a non-mutating preview for reversing one financial movement and its canonical transaction. */
    public MovementReversalPreview previewMovementReversal(
            long movementId,
            LocalDate reversalDate,
            String reason)
    {
        if (reversalDate == null)
        {
            throw new IllegalArgumentException("reversalDate is required");
        }
        String normalizedReason = requireText(reason, "reason");
        try (EntityManager em = jpa.em())
        {
            Company company = new CompanyOwnershipService(jpa).requireCompany(
                    em, normalizeCompanyCode(companyCodeSupplier.get()));
            InventoryMovement original = requireMovement(em, movementId);
            return buildReversalPreview(
                    em,
                    company,
                    original,
                    reversalDate,
                    normalizedReason,
                    requirePortableId(transactionPortableIdSupplier.get(),
                            "Inventory reversal transaction portable identity"),
                    requirePortableId(movementPortableIdSupplier.get(),
                            "Inventory reversal movement portable identity"));
        }
    }

    /** Atomically reverses the canonical transaction and records the inverse quantity movement. */
    public InventoryMovementView reverseMovement(MovementReversalPreview preview, String actor)
    {
        String normalizedActor = requireText(ServiceAuthorization.actor(
                authorizationGuard,
                ApplicationPermission.BOOKKEEPING_WRITE,
                companyCodeSupplier.get(),
                "reverse inventory movement",
                actor), "actor");
        Objects.requireNonNull(preview, "preview");
        String activeCompany = normalizeCompanyCode(companyCodeSupplier.get());
        if (!activeCompany.equals(preview.companyCode()))
        {
            throw new IllegalStateException(
                    "Active company changed after inventory reversal preview; reopen the preview");
        }
        try (EntityManager em = jpa.em())
        {
            InventoryMovement existing = movementByPortableId(em, preview.reversalMovementPortableId());
            if (existing != null)
            {
                if (!preview.companyCode().equals(existing.getInventoryItem().getCompany().getCode())
                        || !preview.inventoryItemId().equals(existing.getInventoryItem().getId())
                        || existing.getTransaction() == null
                        || !preview.reversalTransactionPortableId().equals(
                        existing.getTransaction().getPortableId())
                        || preview.quantityChange().compareTo(scale(existing.getQuantityChange())) != 0
                        || preview.quantityAfter().compareTo(scale(existing.getResultingQuantity())) != 0
                        || preview.valueChange().compareTo(scale(existing.getValueChange())) != 0
                        || preview.carryingValueAfter().compareTo(scale(existing.getResultingCarryingValue())) != 0)
                {
                    throw new IllegalStateException(
                            "Inventory reversal portable identity is already used by a different operation");
                }
                return toMovementView(em, existing);
            }

            em.getTransaction().begin();
            try
            {
                Company company = new CompanyOwnershipService(jpa).requireCompany(em, activeCompany);
                InventoryMovement original = requireMovement(em, preview.originalMovementId());
                InventoryItem item = em.find(
                        InventoryItem.class, original.getInventoryItem().getId(), LockModeType.PESSIMISTIC_WRITE);
                Txn originalTransaction = em.find(
                        Txn.class, original.getTransaction().getId(), LockModeType.PESSIMISTIC_WRITE);
                original.setInventoryItem(item);
                original.setTransaction(originalTransaction);
                MovementReversalPreview refreshed = buildReversalPreview(
                        em,
                        company,
                        original,
                        preview.reversalDate(),
                        preview.reason(),
                        preview.reversalTransactionPortableId(),
                        preview.reversalMovementPortableId());
                if (!preview.equals(refreshed))
                {
                    throw new IllegalStateException(
                            "Inventory movement, quantity, transaction, or company changed after reversal preview; reopen the preview");
                }
                validateReversalPortableIdentityAvailability(em, preview);

                Txn reversal = transactionCorrectionService.reverse(
                        em,
                        company,
                        originalTransaction,
                        preview.reversalDate(),
                        normalizedActor,
                        preview.reason(),
                        preview.reversalTransactionPortableId());
                item.setQuantity(preview.quantityAfter());
                item.setCarryingValue(preview.carryingValueAfter());
                item.setUnitValue(preview.averageUnitValueAfter());
                item.touchUpdatedAt();

                InventoryMovement correction = new InventoryMovement();
                correction.initializePortableIdentity(preview.reversalMovementPortableId());
                correction.setInventoryItem(item);
                correction.setMovementDate(preview.reversalDate());
                correction.setMovementType(InventoryMovement.MovementType.ADJUSTMENT);
                correction.setQuantityChange(preview.quantityChange());
                correction.setResultingQuantity(preview.quantityAfter());
                correction.setUnitValue(preview.unitValue());
                correction.setValueChange(preview.valueChange());
                correction.setResultingCarryingValue(preview.carryingValueAfter());
                correction.setTransaction(reversal);
                correction.setNotes("Reversal of movement " + original.getId() + ": " + preview.reason());
                em.persist(correction);
                em.flush();
                em.persist(reversalAudit(company, normalizedActor, item, correction, preview));
                em.flush();

                InventoryMovementView result = toMovementView(em, correction);
                em.getTransaction().commit();
                return result;
            }
            catch (RuntimeException ex)
            {
                rollback(em);
                throw ex;
            }
        }
    }

    public List<InventoryMovementView> listMovements(String companyCode)
    {
        try (EntityManager em = jpa.em())
        {
            return em.createQuery("""
                    select m from InventoryMovement m
                    join fetch m.inventoryItem i
                    join fetch i.company c
                    left join fetch m.transaction
                    where c.code = :companyCode
                    order by m.movementDate desc, m.id desc
                    """, InventoryMovement.class)
                    .setParameter("companyCode", normalizeCompanyCode(companyCode))
                    .getResultList()
                    .stream()
                    .map(movement -> toMovementView(em, movement))
                    .toList();
        }
    }

    /** Creates an inventory item inside an interchange caller's existing transaction. */
    public InventoryItem createForImport(
            EntityManager em,
            Company company,
            InventoryItemCommand command,
            UUID portableId,
            Instant createdAt,
            Instant updatedAt)
    {
        Objects.requireNonNull(em, "em");
        Objects.requireNonNull(company, "company");
        if (!em.getTransaction().isActive())
        {
            throw new IllegalStateException("Inventory-item import requires an active caller-owned transaction");
        }
        if (command == null || command.companyCode() == null
                || !company.getCode().equalsIgnoreCase(command.companyCode().trim()))
        {
            throw new IllegalArgumentException("Inventory-item import company does not match the command");
        }
        InventoryItem item = new InventoryItem();
        apply(em, item, command);
        item.initializeImportMetadata(portableId, createdAt, updatedAt);
        em.persist(item);
        return item;
    }

    /** Records source movement history without creating another accounting transaction. */
    public InventoryMovement recordMovementForImport(
            EntityManager em,
            Company company,
            InventoryItem item,
            LocalDate movementDate,
            InventoryMovement.MovementType movementType,
            BigDecimal quantityChange,
            BigDecimal resultingQuantity,
            BigDecimal unitValue,
            Txn transaction,
            String notes,
            UUID portableId,
            Instant createdAt)
    {
        return recordMovementForImport(em, company, item, movementDate, movementType,
                quantityChange, resultingQuantity, unitValue,
                scale(quantityChange).multiply(scale(unitValue)).setScale(4, RoundingMode.HALF_UP),
                scale(resultingQuantity).multiply(scale(unitValue)).setScale(4, RoundingMode.HALF_UP),
                transaction, notes, portableId, createdAt);
    }

    /** Records versioned source valuation facts without recomputing their rounding history. */
    public InventoryMovement recordMovementForImport(
            EntityManager em,
            Company company,
            InventoryItem item,
            LocalDate movementDate,
            InventoryMovement.MovementType movementType,
            BigDecimal quantityChange,
            BigDecimal resultingQuantity,
            BigDecimal unitValue,
            BigDecimal valueChange,
            BigDecimal resultingCarryingValue,
            Txn transaction,
            String notes,
            UUID portableId,
            Instant createdAt)
    {
        Objects.requireNonNull(em, "em");
        Objects.requireNonNull(company, "company");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(movementType, "movementType");
        if (!em.getTransaction().isActive())
        {
            throw new IllegalStateException("Inventory-movement import requires an active caller-owned transaction");
        }
        if (movementDate == null)
        {
            throw new IllegalArgumentException("movementDate is required");
        }
        if (quantityChange == null || quantityChange.compareTo(BigDecimal.ZERO) == 0)
        {
            throw new IllegalArgumentException("Inventory movement quantity change must be nonzero");
        }
        if (resultingQuantity == null || resultingQuantity.compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Inventory movement resulting quantity must be nonnegative");
        }
        if (unitValue == null || unitValue.compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Inventory movement unit value must be nonnegative");
        }
        if (valueChange == null || resultingCarryingValue == null
                || resultingCarryingValue.compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Inventory movement valuation facts are required and carrying value must be nonnegative");
        }
        if (resultingQuantity.signum() == 0 && resultingCarryingValue.signum() != 0)
        {
            throw new IllegalArgumentException("Zero resulting quantity requires zero carrying value");
        }
        CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
        ownership.ensureOwnedBy(em, company, item, "Inventory item");
        if (transaction != null)
        {
            ownership.ensureOwnedBy(em, company, transaction, "Inventory movement transaction");
        }
        InventoryMovement movement = new InventoryMovement();
        movement.setInventoryItem(item);
        movement.setMovementDate(movementDate);
        movement.setMovementType(movementType);
        movement.setQuantityChange(scale(quantityChange));
        movement.setResultingQuantity(scale(resultingQuantity));
        movement.setUnitValue(scale(unitValue));
        movement.setValueChange(scale(valueChange));
        movement.setResultingCarryingValue(scale(resultingCarryingValue));
        movement.setTransaction(transaction);
        movement.setNotes(notes);
        movement.initializeImportMetadata(portableId, createdAt);
        em.persist(movement);
        return movement;
    }

    private MovementReversalPreview buildReversalPreview(
            EntityManager em,
            Company company,
            InventoryMovement original,
            LocalDate reversalDate,
            String reason,
            UUID reversalTransactionPortableId,
            UUID reversalMovementPortableId)
    {
        CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
        InventoryItem item = original.getInventoryItem();
        Txn originalTransaction = original.getTransaction();
        ownership.ensureOwnedBy(em, company, item, "Inventory item");
        if (originalTransaction == null)
        {
            throw new IllegalStateException(
                    "Only a financial inventory movement with a canonical transaction can be reversed here");
        }
        ownership.ensureOwnedBy(em, company, originalTransaction, "Inventory movement transaction");
        if (!"ENTERED".equals(originalTransaction.getStatus()))
        {
            throw new IllegalStateException("Only an entered inventory movement transaction can be reversed");
        }
        Long reversalCount = em.createQuery("""
                select count(m) from InventoryMovement m
                where m.inventoryItem = :item
                  and m.transaction.reversalOf = :transaction
                """, Long.class)
                .setParameter("item", item)
                .setParameter("transaction", originalTransaction)
                .getSingleResult();
        if (reversalCount > 0)
        {
            throw new IllegalStateException("Inventory movement " + original.getId() + " is already reversed");
        }
        requireTransactionOutsideCompletedReconciliation(em, originalTransaction.getId());
        PeriodCloseRangeService.requireOpen(
                em, company.getCode(), reversalDate, "reverse inventory movement");

        BigDecimal current = scale(item.getQuantity());
        BigDecimal currentCarryingValue = scale(item.getCarryingValue());
        BigDecimal change = scale(original.getQuantityChange()).negate();
        BigDecimal resulting = current.add(change).setScale(4, RoundingMode.HALF_UP);
        if (resulting.signum() < 0)
        {
            throw new IllegalStateException(
                    "Reversing inventory movement " + original.getId() + " would make quantity negative");
        }
        BigDecimal valueChange = scale(original.getValueChange()).negate();
        BigDecimal resultingCarryingValue = currentCarryingValue.add(valueChange).setScale(4, RoundingMode.HALF_UP);
        if (resultingCarryingValue.signum() < 0)
        {
            throw new IllegalStateException(
                    "Reversing inventory movement " + original.getId() + " would make carrying value negative");
        }
        if (resulting.signum() == 0 && resultingCarryingValue.signum() != 0)
        {
            throw new IllegalStateException("Reversal would leave carrying value without quantity");
        }
        requireNotBeforeLatestMovement(em, item, reversalDate);
        BigDecimal unitValue = scale(original.getUnitValue());
        BigDecimal extendedValue = valueChange.abs();
        BigDecimal averageAfter = average(resultingCarryingValue, resulting);
        return new MovementReversalPreview(
                company.getCode(),
                original.getId(),
                original.getPortableId(),
                originalTransaction.getId(),
                originalTransaction.getPortableId(),
                item.getId(),
                item.getName(),
                original.getMovementType(),
                original.getMovementDate(),
                reversalDate,
                current,
                change,
                resulting,
                unitValue,
                extendedValue,
                valueChange,
                currentCarryingValue,
                resultingCarryingValue,
                averageAfter,
                reversalTransactionPortableId,
                reversalMovementPortableId,
                reason);
    }

    private static InventoryMovement requireMovement(EntityManager em, long movementId)
    {
        return em.createQuery("""
                select m from InventoryMovement m
                join fetch m.inventoryItem i
                join fetch i.company
                join fetch i.inventoryAccount
                join fetch i.fund
                left join fetch m.transaction
                where m.id = :id
                """, InventoryMovement.class)
                .setParameter("id", movementId)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Inventory movement not found: " + movementId));
    }

    private static void requireTransactionOutsideCompletedReconciliation(EntityManager em, long transactionId)
    {
        Number legacy = (Number) em.createNativeQuery("""
                select count(*)
                from txn_reconciliation_protection p
                join reconciliation_run r on r.id = p.reconciliation_run_id
                where p.txn_id = ? and r.status = 'COMPLETED'
                """)
                .setParameter(1, transactionId)
                .getSingleResult();
        Number nativeReconciliation = (Number) em.createNativeQuery("""
                select count(*)
                from bank_reconciliation_session s
                join bank_reconciliation_match m on m.session_id = s.id
                join txn_split ts on ts.id = m.txn_split_id
                where ts.txn_id = ? and s.status = 'FINALIZED'
                """)
                .setParameter(1, transactionId)
                .getSingleResult();
        if (legacy.longValue() > 0 || nativeReconciliation.longValue() > 0)
        {
            throw new IllegalStateException(
                    "Inventory movement transaction " + transactionId
                            + " is protected by a completed or finalized reconciliation");
        }
    }

    private static void validateReversalPortableIdentityAvailability(
            EntityManager em,
            MovementReversalPreview preview)
    {
        Long movementCount = em.createQuery(
                        "select count(m) from InventoryMovement m where m.portableId = :portableId", Long.class)
                .setParameter("portableId", preview.reversalMovementPortableId())
                .getSingleResult();
        Long transactionCount = em.createQuery(
                        "select count(t) from Txn t where t.portableId = :portableId", Long.class)
                .setParameter("portableId", preview.reversalTransactionPortableId())
                .getSingleResult();
        if (movementCount > 0 || transactionCount > 0)
        {
            throw new IllegalStateException("Inventory reversal portable identity is already in use");
        }
    }

    private static AuditEvent reversalAudit(
            Company company,
            String actor,
            InventoryItem item,
            InventoryMovement correction,
            MovementReversalPreview preview)
    {
        AuditEvent event = new AuditEvent();
        event.setCompany(company);
        event.setActor(actor);
        event.setActionType("INVENTORY_MOVEMENT_REVERSED");
        event.setEntityType("InventoryMovement");
        event.setEntityId(Long.toString(correction.getId()));
        event.setSummary("Reversed inventory movement " + preview.originalMovementId()
                + " for " + item.getName());
        event.setBeforeValue("quantity=" + preview.quantityBefore()
                + ",originalMovementId=" + preview.originalMovementId());
        event.setAfterValue("quantity=" + preview.quantityAfter()
                + ",reversalTransactionId=" + correction.getTransaction().getId());
        event.setReason(preview.reason());
        return event;
    }

    private MovementPreview buildPreview(
            EntityManager em,
            Company company,
            InventoryItem item,
            InventoryMovementCommand command,
            UUID transactionPortableId,
            UUID movementPortableId)
    {
        validateMovement(command);
        CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
        ownership.ensureOwnedBy(em, company, item, "Inventory item");
        if (!company.isActive())
        {
            throw new IllegalStateException("Company " + company.getCode() + " is inactive");
        }
        if (item.getStatus() != InventoryItem.Status.ACTIVE)
        {
            throw new IllegalStateException("Only active inventory items can receive movement records");
        }

        Account inventoryAccount = item.getInventoryAccount();
        Fund inventoryFund = item.getFund();
        ownership.ensureOwnedBy(em, company, inventoryAccount, "Inventory account");
        ownership.ensureOwnedBy(em, company, inventoryFund, "Inventory fund");
        validateInventoryAccount(inventoryAccount);
        requireUsableAccount(inventoryAccount, "Inventory account", command.movementDate());
        requireUsableFund(inventoryFund, command.movementDate());

        BigDecimal current = scale(item.getQuantity());
        BigDecimal carryingBefore = scale(item.getCarryingValue());
        BigDecimal requested = scale(command.quantity());
        BigDecimal change = switch (command.movementType())
        {
            case RECEIPT -> requested;
            case ISSUE -> requested.negate();
            case ADJUSTMENT -> requested.subtract(current);
        };
        if (change.signum() == 0)
        {
            throw new IllegalArgumentException("Inventory adjustment must change the current quantity");
        }
        BigDecimal resulting = current.add(change).setScale(4, RoundingMode.HALF_UP);
        if (resulting.signum() < 0)
        {
            throw new IllegalArgumentException("Inventory movement cannot make quantity negative");
        }

        requireNotBeforeLatestMovement(em, item, command.movementDate());
        boolean financial = item.getFinancialTreatment() == InventoryItem.FinancialTreatment.CAPITALIZED_INVENTORY;
        BigDecimal appliedUnitCost;
        BigDecimal valueChange;
        if (!financial)
        {
            if (command.unitCost() != null && scale(command.unitCost()).signum() != 0)
            {
                throw new IllegalArgumentException("Expensed supplies cannot carry an inventory movement cost");
            }
            appliedUnitCost = BigDecimal.ZERO.setScale(4);
            valueChange = BigDecimal.ZERO.setScale(4);
        }
        else if (change.signum() > 0)
        {
            if (command.unitCost() == null || command.unitCost().signum() <= 0)
            {
                throw new IllegalArgumentException("Receipt and upward adjustment cost is required");
            }
            appliedUnitCost = scale(command.unitCost());
            valueChange = change.multiply(appliedUnitCost).setScale(2, RoundingMode.HALF_UP).setScale(4);
        }
        else
        {
            if (command.unitCost() != null)
            {
                throw new IllegalArgumentException("Issue and downward adjustment use the current moving average cost");
            }
            appliedUnitCost = average(carryingBefore, current);
            BigDecimal issuedValue = change.abs().compareTo(current) == 0
                    ? carryingBefore
                    : carryingBefore.multiply(change.abs()).divide(current, 2, RoundingMode.HALF_UP).setScale(4);
            valueChange = issuedValue.negate();
        }
        BigDecimal carryingAfter = carryingBefore.add(valueChange).setScale(4, RoundingMode.HALF_UP);
        if (resulting.signum() == 0)
        {
            carryingAfter = BigDecimal.ZERO.setScale(4);
        }
        BigDecimal averageAfter = average(carryingAfter, resulting);
        BigDecimal unitValue = appliedUnitCost;
        BigDecimal extendedValue = valueChange.abs();
        Account offsetAccount = null;
        TransactionCommand transactionCommand = null;
        Activity activity = null;
        BudgetCategory budget = null;
        if (financial)
        {
            if ((command.activityId() != null) == command.nonEventConfirmed())
            {
                throw new IllegalArgumentException("Choose an Event or explicitly confirm Non-event, but not both");
            }
            if (command.activityId() != null)
            {
                activity = require(em, Activity.class, command.activityId(), "Event");
                ownership.ensureOwnedBy(em, company, activity, "Event");
                if (!activity.isActive())
                {
                    throw new IllegalStateException("Event is inactive");
                }
            }
            if (command.budgetCategoryId() != null)
            {
                budget = require(em, BudgetCategory.class, command.budgetCategoryId(), "Budget category");
                ownership.ensureOwnedBy(em, company, budget, "Budget category");
                if (!budget.isActive()
                        || (budget.getEffectiveFrom() != null && command.movementDate().isBefore(budget.getEffectiveFrom()))
                        || (budget.getEffectiveTo() != null && command.movementDate().isAfter(budget.getEffectiveTo())))
                {
                    throw new IllegalStateException("Budget category is inactive or outside its effective dates");
                }
            }
            if (extendedValue.signum() == 0)
            {
                throw new IllegalArgumentException(
                        "Inventory movement value rounds to zero at ledger precision; adjust quantity or unit value");
            }
            offsetAccount = require(em, Account.class, command.offsetAccountId(), "Offset account");
            ownership.ensureOwnedBy(em, company, offsetAccount, "Offset account");
            if (Objects.equals(offsetAccount.getId(), inventoryAccount.getId()))
            {
                throw new ConfigurationFailure.Selection(ConfigurationFailure.Kind.ACCOUNT, offsetAccount.getId(), "Offset account", "Offset account must differ from the inventory account");
            }
            requireUsableAccount(offsetAccount, "Offset account", command.movementDate());
            requireOutsideFinalizedReconciliation(
                    em, company, offsetAccount, command.movementDate(), "record inventory movement");
            transactionCommand = movementTransaction(
                    item, command, change, extendedValue, inventoryAccount, offsetAccount, inventoryFund);
        }
        else
        {
            if (command.activityId() != null || command.budgetCategoryId() != null)
            {
                throw new IllegalArgumentException("Nonfinancial movements cannot carry accounting Event/Budget tags");
            }
            if (!command.nonfinancialConfirmed())
            {
                throw new IllegalArgumentException(
                        "Zero-value inventory requires explicit nonfinancial movement confirmation");
            }
            if (command.offsetAccountId() != null)
            {
                throw new IllegalArgumentException("A nonfinancial movement must not select an offset account");
            }
        }

        PeriodCloseRangeService.requireOpen(
                em, company.getCode(), command.movementDate(), "record inventory movement");
        return new MovementPreview(
                company.getCode(),
                item.getId(),
                item.getPortableId(),
                item.getName(),
                command,
                command.movementType(),
                command.movementDate(),
                current,
                change,
                resulting,
                unitValue,
                extendedValue,
                valueChange,
                carryingBefore,
                carryingAfter,
                averageAfter,
                financial,
                inventoryAccount.getId(),
                inventoryAccount.getCode(),
                inventoryAccount.getName(),
                offsetAccount == null ? null : offsetAccount.getId(),
                offsetAccount == null ? "" : offsetAccount.getCode(),
                offsetAccount == null ? "" : offsetAccount.getName(),
                inventoryFund.getId(),
                inventoryFund.getCode(),
                inventoryFund.getName(),
                transactionCommand,
                transactionPortableId,
                movementPortableId,
                blankToNull(command.notes()),
                activity == null ? (financial ? "Non-event" : "Not financial") : activity.getCode() + " — " + activity.getName(),
                budget == null ? "No budget category" : budget.getCode() + " — " + budget.getName());
    }

    private static TransactionCommand movementTransaction(
            InventoryItem item,
            InventoryMovementCommand command,
            BigDecimal change,
            BigDecimal amount,
            Account inventoryAccount,
            Account offsetAccount,
            Fund fund)
    {
        boolean increase = change.signum() > 0;
        String lineNote = "Inventory " + command.movementType().name().toLowerCase()
                + ": " + item.getName();
        TransactionLineCommand inventoryLine = new TransactionLineCommand(
                inventoryAccount.getId(), fund.getId(), null, null, null,
                increase ? amount : ZERO,
                increase ? ZERO : amount,
                false, lineNote);
        TransactionLineCommand offsetLine = new TransactionLineCommand(
                offsetAccount.getId(), fund.getId(), command.budgetCategoryId(), command.activityId(), null,
                increase ? ZERO : amount,
                increase ? amount : ZERO,
                false, lineNote);
        return new TransactionCommand(
                command.movementDate(),
                null,
                lineNote,
                AccountClassification.isBank(offsetAccount) ? offsetAccount.getId() : null,
                List.of(inventoryLine, offsetLine));
    }

    private static void requireUsableAccount(Account account, String label, LocalDate movementDate)
    {
        if (!account.isActive())
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.ACCOUNT, account.getId(), label, label + " is inactive");
        }
        if (!account.isPosting())
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.ACCOUNT, account.getId(), label, label + " is not a posting account");
        }
        if (account.getEffectiveFrom() != null && movementDate.isBefore(account.getEffectiveFrom()))
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.ACCOUNT, account.getId(), label, label + " is not effective on " + movementDate);
        }
        if (account.getEffectiveTo() != null && movementDate.isAfter(account.getEffectiveTo()))
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.ACCOUNT, account.getId(), label, label + " is not effective on " + movementDate);
        }
    }

    private static void requireUsableFund(Fund fund, LocalDate movementDate)
    {
        if (!fund.isActive())
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.FUND, fund.getId(), "Fund", "Inventory fund is inactive");
        }
        if (fund.getEffectiveFrom() != null && movementDate.isBefore(fund.getEffectiveFrom()))
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.FUND, fund.getId(), "Fund", "Inventory fund is not effective on " + movementDate);
        }
        if (fund.getEffectiveTo() != null && movementDate.isAfter(fund.getEffectiveTo()))
        {
            throw new ConfigurationFailure.State(ConfigurationFailure.Kind.FUND, fund.getId(), "Fund", "Inventory fund is not effective on " + movementDate);
        }
    }

    private static void requireOutsideFinalizedReconciliation(
            EntityManager em,
            Company company,
            Account account,
            LocalDate movementDate,
            String operation)
    {
        if (!AccountClassification.isBank(account))
        {
            return;
        }
        Number protectedCount = (Number) em.createNativeQuery("""
                select count(*)
                  from bank_reconciliation_session s
                  join company_bank_account b on b.id = s.bank_account_id
                 where s.company_id = ?
                   and b.account_id = ?
                   and s.status = 'FINALIZED'
                   and ? between s.statement_start_date and s.statement_end_date
                """)
                .setParameter(1, company.getId())
                .setParameter(2, account.getId())
                .setParameter(3, movementDate)
                .getSingleResult();
        if (protectedCount.longValue() > 0)
        {
            throw new IllegalStateException(
                    "Cannot " + operation + " because " + movementDate
                            + " is inside a finalized reconciliation for offset account " + account.getCode());
        }
    }

    private static void validatePortableIdentityAvailability(EntityManager em, MovementPreview preview)
    {
        Long movementCount = em.createQuery(
                        "select count(m) from InventoryMovement m where m.portableId = :portableId", Long.class)
                .setParameter("portableId", preview.movementPortableId())
                .getSingleResult();
        if (movementCount > 0)
        {
            throw new IllegalStateException(
                    "Inventory movement portable identity is already in use: " + preview.movementPortableId());
        }
        if (preview.financial())
        {
            Long transactionCount = em.createQuery(
                            "select count(t) from Txn t where t.portableId = :portableId", Long.class)
                    .setParameter("portableId", preview.transactionPortableId())
                    .getSingleResult();
            if (transactionCount > 0)
            {
                throw new IllegalStateException(
                        "Inventory transaction portable identity is already in use: "
                                + preview.transactionPortableId());
            }
        }
    }

    private static InventoryMovement movementByPortableId(EntityManager em, UUID portableId)
    {
        return em.createQuery("""
                select m from InventoryMovement m
                join fetch m.inventoryItem i
                join fetch i.company
                left join fetch m.transaction
                where m.portableId = :portableId
                """, InventoryMovement.class)
                .setParameter("portableId", portableId)
                .getResultStream()
                .findFirst()
                .orElse(null);
    }

    private static AuditEvent inventoryAudit(
            Company company,
            String actor,
            InventoryItem item,
            InventoryMovement movement,
            MovementPreview preview)
    {
        AuditEvent event = new AuditEvent();
        event.setCompany(company);
        event.setActor(actor);
        event.setActionType("INVENTORY_MOVEMENT_RECORDED");
        event.setEntityType("InventoryMovement");
        event.setEntityId(Long.toString(movement.getId()));
        event.setSummary("Recorded " + preview.movementType().name().toLowerCase()
                + " for inventory item " + item.getName());
        event.setBeforeValue("quantity=" + preview.quantityBefore()
                + ",unitValue=" + preview.unitValue());
        event.setAfterValue("quantity=" + preview.quantityAfter()
                + ",value=" + preview.extendedValue()
                + ",transactionId=" + (movement.getTransaction() == null
                ? "nonfinancial" : movement.getTransaction().getId()));
        event.setReason(preview.notes());
        return event;
    }

    private static AuditEvent inventoryStatusAudit(
            Company company,
            String actor,
            InventoryItem item,
            InventoryItem.Status before,
            InventoryItem.Status after,
            String reason)
    {
        AuditEvent event = new AuditEvent();
        event.setCompany(company);
        event.setActor(actor);
        event.setActionType("INVENTORY_ITEM_STATUS_CHANGED");
        event.setEntityType("InventoryItem");
        event.setEntityId(Long.toString(item.getId()));
        event.setSummary("Changed inventory item " + item.getName() + " from " + before + " to " + after);
        event.setBeforeValue("status=" + before + ",quantity=" + scale(item.getQuantity()));
        event.setAfterValue("status=" + after + ",quantity=" + scale(item.getQuantity()));
        event.setReason(reason);
        return event;
    }

    private void apply(EntityManager em, InventoryItem item, InventoryItemCommand command)
    {
        validateCommand(command);
        Company company = em.createQuery("select c from Company c where c.code = :code", Company.class)
                .setParameter("code", normalizeCompanyCode(command.companyCode()))
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Company not found: " + command.companyCode()));
        Account account = require(em, Account.class, command.inventoryAccountId(), "Inventory account");
        Fund fund = require(em, Fund.class, command.fundId(), "Fund");
        CompanyOwnershipService ownership = new CompanyOwnershipService(jpa);
        ownership.ensureOwnedBy(em, company, account, "Inventory account");
        ownership.ensureOwnedBy(em, company, fund, "Inventory fund");
        validateInventoryAccount(account);

        item.setCompany(company);
        item.setInventoryAccount(account);
        item.setFund(fund);
        item.setName(command.name().trim());
        item.setItemType(command.itemType().trim());
        item.setQuantity(scale(command.quantity()));
        item.setUnit(command.unit().trim());
        item.setUnitValue(scale(command.unitValue()));
        item.setCarryingValue(scale(command.quantity()).multiply(scale(command.unitValue()))
                .setScale(4, RoundingMode.HALF_UP));
        item.setValuationMethod(InventoryItem.ValuationMethod.MOVING_WEIGHTED_AVERAGE);
        item.setFinancialTreatment(normalizedFinancialTreatment(command));
        item.setAcquisitionDate(command.acquisitionDate());
        item.setCustodian(blankToNull(command.custodian()));
        item.setStorageLocation(blankToNull(command.storageLocation()));
        item.setCondition(command.condition() == null ? InventoryItem.Condition.UNKNOWN : command.condition());
        item.setStatus(command.status() == null ? InventoryItem.Status.ACTIVE : command.status());
        item.setNotes(command.notes());
    }

    private static InventoryMovement movement(InventoryItem item,
                                              InventoryMovement.MovementType type,
                                              BigDecimal quantityChange,
                                              BigDecimal resultingQuantity,
                                              BigDecimal valueChange,
                                              BigDecimal resultingCarryingValue,
                                              BigDecimal appliedUnitCost,
                                              LocalDate movementDate,
                                              String notes)
    {
        InventoryMovement movement = new InventoryMovement();
        movement.setInventoryItem(item);
        movement.setMovementDate(movementDate);
        movement.setMovementType(type);
        movement.setQuantityChange(scale(quantityChange));
        movement.setResultingQuantity(scale(resultingQuantity));
        movement.setUnitValue(scale(appliedUnitCost));
        movement.setValueChange(scale(valueChange));
        movement.setResultingCarryingValue(scale(resultingCarryingValue));
        movement.setNotes(notes);
        return movement;
    }

    private static void requireInteractiveCreateStatus(InventoryItemCommand command)
    {
        if (command.status() != null && command.status() != InventoryItem.Status.ACTIVE)
        {
            throw new IllegalStateException(
                    "New interactive inventory items must start ACTIVE; use the explicit lifecycle action after creation");
        }
    }

    private static void requireInteractiveStatusUnchanged(
            InventoryItem item,
            InventoryItemCommand command)
    {
        if (command.status() != null && command.status() != item.getStatus())
        {
            throw new IllegalStateException(
                    "Inventory status changes use the explicit lifecycle action");
        }
    }

    private static void validateCommand(InventoryItemCommand command)
    {
        if (command == null)
        {
            throw new IllegalArgumentException("command is required");
        }
        if (command.companyCode() == null || command.companyCode().isBlank())
        {
            throw new IllegalArgumentException("companyCode is required");
        }
        if (command.name() == null || command.name().isBlank())
        {
            throw new IllegalArgumentException("Item name is required");
        }
        if (command.itemType() == null || command.itemType().isBlank())
        {
            throw new IllegalArgumentException("Item type is required");
        }
        if (command.quantity() == null || command.quantity().compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Quantity must be nonnegative");
        }
        if (command.unit() == null || command.unit().isBlank())
        {
            throw new IllegalArgumentException("Unit is required");
        }
        if (command.unitValue() == null || command.unitValue().compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Value must be nonnegative");
        }
        if (normalizedFinancialTreatment(command) == InventoryItem.FinancialTreatment.EXPENSED_SUPPLY
                && scale(command.unitValue()).signum() != 0)
        {
            throw new IllegalArgumentException("Expensed supplies must have zero inventory unit value");
        }
        if (command.acquisitionDate() == null)
        {
            throw new IllegalArgumentException("Acquisition date is required");
        }
    }

    private void requireActiveCompanyCommand(InventoryItemCommand command)
    {
        String activeCompany = normalizeCompanyCode(companyCodeSupplier.get());
        if (!activeCompany.equals(normalizeCompanyCode(command.companyCode())))
        {
            throw new IllegalStateException(
                    "Inventory command company " + normalizeCompanyCode(command.companyCode())
                            + " does not match active company " + activeCompany);
        }
    }

    private static void validateMovement(InventoryMovementCommand command)
    {
        if (command == null)
        {
            throw new IllegalArgumentException("movement command is required");
        }
        if (command.movementType() == null)
        {
            throw new IllegalArgumentException("Movement type is required");
        }
        if (command.quantity() == null)
        {
            throw new IllegalArgumentException("Movement quantity is required");
        }
        if (command.movementType() == InventoryMovement.MovementType.ADJUSTMENT
                && command.quantity().compareTo(BigDecimal.ZERO) < 0)
        {
            throw new IllegalArgumentException("Adjusted inventory quantity must be nonnegative");
        }
        if (command.movementType() != InventoryMovement.MovementType.ADJUSTMENT
                && command.quantity().compareTo(BigDecimal.ZERO) <= 0)
        {
            throw new IllegalArgumentException("Movement quantity must be greater than zero");
        }
        if (command.movementDate() == null)
        {
            throw new IllegalArgumentException("Movement date is required");
        }
    }

    private static void validateInventoryAccount(Account account)
    {
        if (account.getAccountType() != AccountType.ASSET || account.getSubtype() != AccountSubtype.INVENTORY)
        {
            throw new ConfigurationFailure.Selection(ConfigurationFailure.Kind.ACCOUNT, account.getId(), "Inventory account", "Inventory account must be an ASSET/INVENTORY account");
        }
    }

    private static InventoryItemView toView(InventoryItem item)
    {
        BigDecimal quantity = scale(item.getQuantity());
        BigDecimal unitValue = scale(item.getUnitValue());
        return new InventoryItemView(
                item.getId(),
                item.getCompany().getCode(),
                item.getInventoryAccount().getId(),
                item.getInventoryAccount().getCode(),
                item.getInventoryAccount().getName(),
                item.getFund().getId(),
                item.getFund().getCode(),
                item.getFund().getName(),
                item.getName(),
                item.getItemType(),
                quantity,
                item.getUnit(),
                unitValue,
                scale(item.getCarryingValue()),
                item.getFinancialTreatment(),
                item.getAcquisitionDate(),
                item.getCustodian() == null ? "" : item.getCustodian(),
                item.getStorageLocation() == null ? "" : item.getStorageLocation(),
                item.getCondition(),
                item.getStatus(),
                item.getNotes() == null ? "" : item.getNotes());
    }

    private static InventoryItem.FinancialTreatment normalizedFinancialTreatment(InventoryItemCommand command)
    {
        return command.financialTreatment() == null
                ? InventoryItem.FinancialTreatment.CAPITALIZED_INVENTORY
                : command.financialTreatment();
    }

    private static boolean sameMovementTags(EntityManager em, InventoryMovement movement, MovementPreview preview)
    {
        if (movement.getTransaction() == null)
        {
            return preview.command().activityId() == null && preview.command().budgetCategoryId() == null;
        }
        List<TxnSplit> splits = em.createQuery("from TxnSplit s where s.txn = :txn order by s.id", TxnSplit.class)
                .setParameter("txn", movement.getTransaction()).getResultList();
        if (splits.size() != 2)
        {
            return false;
        }
        TxnSplit offset = splits.get(1);
        return Objects.equals(preview.command().activityId(), offset.getActivity() == null ? null : offset.getActivity().getId())
                && Objects.equals(preview.command().budgetCategoryId(), offset.getBudgetCategory() == null ? null : offset.getBudgetCategory().getId());
    }

    private static InventoryMovementView toMovementView(EntityManager em, InventoryMovement movement)
    {
        List<TxnSplit> splits = movement.getTransaction() == null ? List.of() : em.createQuery(
                "select s from TxnSplit s left join fetch s.activity left join fetch s.budgetCategory "
                        + "where s.txn = :txn order by s.id", TxnSplit.class)
                .setParameter("txn", movement.getTransaction()).getResultList();
        String events = splits.stream().filter(line -> line.getActivity() != null)
                .map(line -> line.getActivity().getCode() + " — " + line.getActivity().getName())
                .distinct().collect(java.util.stream.Collectors.joining("; "));
        String budgets = splits.stream().filter(line -> line.getBudgetCategory() != null)
                .map(line -> line.getBudgetCategory().getCode() + " — " + line.getBudgetCategory().getName())
                .distinct().collect(java.util.stream.Collectors.joining("; "));
        return new InventoryMovementView(
                movement.getId(),
                movement.getInventoryItem().getId(),
                movement.getInventoryItem().getName(),
                movement.getMovementDate(),
                movement.getMovementType(),
                scale(movement.getQuantityChange()),
                scale(movement.getResultingQuantity()),
                scale(movement.getUnitValue()),
                movement.getTransaction() == null ? null : movement.getTransaction().getId(),
                movement.getNotes() == null ? "" : movement.getNotes(),
                events.isEmpty() ? (movement.getTransaction() == null ? "Not financial" : "No event") : events,
                budgets.isEmpty() ? "No budget category" : budgets);
    }

    private static String normalizeCompanyCode(String companyCode)
    {
        return companyCode == null ? "" : companyCode.trim().toUpperCase();
    }

    private static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BigDecimal scale(BigDecimal value)
    {
        return (value == null ? BigDecimal.ZERO : value).setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal average(BigDecimal carryingValue, BigDecimal quantity)
    {
        BigDecimal scaledQuantity = scale(quantity);
        return scaledQuantity.signum() == 0
                ? BigDecimal.ZERO.setScale(4)
                : scale(carryingValue).divide(scaledQuantity, 4, RoundingMode.HALF_UP);
    }

    private static void requireNotBeforeLatestMovement(
            EntityManager em, InventoryItem item, LocalDate movementDate)
    {
        LocalDate latest = em.createQuery("""
                select max(m.movementDate) from InventoryMovement m
                where m.inventoryItem = :item
                """, LocalDate.class)
                .setParameter("item", item)
                .getSingleResult();
        if (latest != null && movementDate.isBefore(latest))
        {
            throw new IllegalArgumentException(
                    "Inventory movement date cannot precede the latest movement date " + latest);
        }
    }

    private static UUID requirePortableId(UUID value, String label)
    {
        if (value == null)
        {
            throw new IllegalArgumentException(label + " is required");
        }
        return value;
    }

    private static String requireText(String value, String label)
    {
        if (value == null || value.isBlank())
        {
            throw new IllegalArgumentException(label + " is required");
        }
        return value.trim();
    }

    private static <T> T require(EntityManager em, Class<T> type, Long id, String label)
    {
        if (id == null)
        {
            throw new IllegalArgumentException(label + " is required");
        }
        T entity = em.find(type, id);
        if (entity == null)
        {
            throw new IllegalArgumentException(label + " not found: " + id);
        }
        return entity;
    }

    private static void rollback(EntityManager em)
    {
        if (em.getTransaction().isActive())
        {
            em.getTransaction().rollback();
        }
    }

    /** Frozen service-owned preview retained through explicit user confirmation. */
    public record MovementPreview(
            String companyCode,
            Long inventoryItemId,
            UUID inventoryItemPortableId,
            String inventoryItemName,
            InventoryMovementCommand command,
            InventoryMovement.MovementType movementType,
            LocalDate movementDate,
            BigDecimal quantityBefore,
            BigDecimal quantityChange,
            BigDecimal quantityAfter,
            BigDecimal unitValue,
            BigDecimal extendedValue,
            BigDecimal valueChange,
            BigDecimal carryingValueBefore,
            BigDecimal carryingValueAfter,
            BigDecimal averageUnitValueAfter,
            boolean financial,
            Long inventoryAccountId,
            String inventoryAccountCode,
            String inventoryAccountName,
            Long offsetAccountId,
            String offsetAccountCode,
            String offsetAccountName,
            Long fundId,
            String fundCode,
            String fundName,
            TransactionCommand transactionCommand,
            UUID transactionPortableId,
            UUID movementPortableId,
            String notes,
            String eventLabel,
            String budgetLabel)
    {
    }

    /** Frozen preview for an immutable financial-movement correction. */
    public record MovementReversalPreview(
            String companyCode,
            Long originalMovementId,
            UUID originalMovementPortableId,
            Long originalTransactionId,
            UUID originalTransactionPortableId,
            Long inventoryItemId,
            String inventoryItemName,
            InventoryMovement.MovementType originalMovementType,
            LocalDate originalMovementDate,
            LocalDate reversalDate,
            BigDecimal quantityBefore,
            BigDecimal quantityChange,
            BigDecimal quantityAfter,
            BigDecimal unitValue,
            BigDecimal extendedValue,
            BigDecimal valueChange,
            BigDecimal carryingValueBefore,
            BigDecimal carryingValueAfter,
            BigDecimal averageUnitValueAfter,
            UUID reversalTransactionPortableId,
            UUID reversalMovementPortableId,
            String reason)
    {
    }
}
