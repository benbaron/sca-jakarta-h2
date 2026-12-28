package org.nonprofitbookkeeping.ui;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Source-level guardrails for Inventory panel navigation. */
class InventoryPanelSourceTest
{
    @Test
    void inventoryItemEditorIsReachedThroughNewOrEditSelected() throws Exception
    {
        String source = Files.readString(Path.of("src/main/java/org/nonprofitbookkeeping/ui/InventoryPanel.java"));

        assertTrue(source.contains("New Item"));
        assertTrue(source.contains("Edit Selected"));
        assertTrue(source.contains("openNewItemEditor"));
        assertTrue(source.contains("openEditItemEditor"));
        assertTrue(source.contains("itemsView.setCenter(itemEditorPanel)"));
        assertTrue(source.contains("itemsView.setCenter(listPanel)"));
    }

    @Test
    void inventoryMovementsUseFrozenPreviewExplicitConfirmationAndCanonicalLinks() throws Exception
    {
        String source = Files.readString(Path.of("src/main/java/org/nonprofitbookkeeping/ui/InventoryPanel.java"));

        assertTrue(source.contains("previewMovement("));
        assertTrue(source.contains("confirmMovement(preview)"));
        assertTrue(source.contains("recordMovement(preview,"));
        assertTrue(source.contains("Zero-value nonfinancial movement (no ledger transaction)"));
        assertTrue(source.contains("Reverse Selected Movement"));
        assertTrue(source.contains("previewMovementReversal("));
        assertTrue(source.contains("reverseMovement(preview,"));
        assertTrue(source.contains("Drill Selected Txn to Ledger"));
        assertTrue(source.contains("inventoryMovementUnitCost"));
        assertTrue(source.contains("Receipt/upward unit cost"));
        assertTrue(source.contains("Carrying value:"));
        assertTrue(source.contains("New moving average:"));
    }
    @Test
    void inventoryStatusIsServiceOwnedRatherThanDirectlyEdited() throws Exception
    {
        String source = Files.readString(Path.of("src/main/java/org/nonprofitbookkeeping/ui/InventoryPanel.java"));

        assertTrue(source.contains("Deactivate Item"));
        assertTrue(source.contains("Reactivate Item"));
        assertTrue(source.contains("Dispose Item"));
        assertTrue(source.contains("changeStatus("));
        assertTrue(source.contains("Items cannot be deleted. Reduce quantity to zero before retiring them."));
        assertTrue(source.contains("private final Label itemStatus"));
        assertFalse(source.contains("itemStatus.getItems().setAll(InventoryItem.Status.values())"));
    }

}
