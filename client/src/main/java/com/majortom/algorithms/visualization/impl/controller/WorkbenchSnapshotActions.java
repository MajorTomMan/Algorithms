package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.snapshot.SnapshotLifecycleEvent;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.visualization.BaseController;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import com.majortom.algorithms.visualization.structure.HashRuntimeTypeSupport;
import com.majortom.algorithms.visualization.structure.InMemoryStructureSnapshotStore;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Owns snapshot commands and the selected source for algorithm input.
 *
 * <p>{@link SnapshotWorkspace} remains a renderer. This class owns the
 * mutating commands and keeps the preview flag in the top-level controller so
 * mode transitions continue to have one source of truth.</p>
 */
final class WorkbenchSnapshotActions {
    private static final DateTimeFormatter SNAPSHOT_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("HH:mm:ss");
    private final MainController owner;
    private final InMemoryStructureSnapshotStore store = new InMemoryStructureSnapshotStore();
    private final Map<String, String> selectedSnapshotIds = new LinkedHashMap<>();
    private SnapshotWorkspace workspace;

    WorkbenchSnapshotActions(MainController owner) {
        this.owner = owner;
    }

    InMemoryStructureSnapshotStore store() {
        return store;
    }

    Map<String, String> selectedSnapshotIds() {
        return selectedSnapshotIds;
    }

    void bindWorkspace(SnapshotWorkspace workspace) {
        this.workspace = workspace;
    }

    void refreshCards() {
        if (owner.activeDefinition == null || owner.snapshotCards == null || workspace == null) return;
        workspace.refresh(owner.activeDefinition.id(), owner.familyName(owner.activeDefinition.id()),
                currentSnapshotSupport(),
                owner.currentSubController == null ? null : owner.currentSubController.structureEvents());
        updateActionState();
    }

    StructureSnapshot<?> selectedSavedSnapshot(boolean fallbackToNewest) {
        return owner.activeDefinition == null || workspace == null ? null
                : workspace.selectedSavedSnapshot(owner.activeDefinition.id(), fallbackToNewest);
    }

    void selectCurrentSnapshotCard() {
        if (owner.activeDefinition == null || owner.currentSubController == null
                || owner.currentSubController.isRunning()) return;
        selectedSnapshotIds.remove(owner.activeDefinition.id());
        if (owner.isStructurePageVisible()) {
            owner.structureSnapshotPreviewActive = false;
            owner.clearStructureSelection();
            owner.currentSubController.showStructureState();
            refreshCards();
            owner.refreshStructureSummary();
            updateActionState();
            owner.updateWorkspaceInteractionState();
            return;
        }
        applyCurrentStructureAlgorithmInput(false);
    }

    void selectSavedSnapshotCard(StructureSnapshot<?> snapshot) {
        if (snapshot == null || owner.activeDefinition == null || owner.currentSubController == null
                || owner.currentSubController.isRunning()
                || !owner.activeDefinition.id().equals(snapshot.moduleId())) return;
        selectedSnapshotIds.put(snapshot.moduleId(), snapshot.id());
        if (owner.isStructurePageVisible()) {
            previewSavedStructureSnapshot(snapshot);
            return;
        }
        SnapshotAlgorithmInputSupport<?> inputSupport = currentAlgorithmInputSupport();
        if (inputSupport != null) {
            applySavedSnapshotAlgorithmInput(snapshot, false);
            return;
        }
        refreshCards();
        refreshAlgorithmInputSource();
    }

    private void previewSavedStructureSnapshot(StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<?> support = currentSnapshotSupport();
        if (support == null || snapshot == null || owner.currentSubController == null
                || owner.currentSubController.isRunning()) return;
        try {
            previewSnapshotUnchecked(support, snapshot);
        } catch (RuntimeException exception) {
            owner.appendSystemLog(I18N.text("message.snapshot.preview_failed"));
            return;
        }
        owner.structureSnapshotPreviewActive = true;
        owner.clearStructureSelection();
        refreshCards();
        owner.refreshStructureSummary();
        updateActionState();
        owner.updateWorkspaceInteractionState();
    }

    void applyCurrentStructureAlgorithmInput(boolean logSelection) {
        SnapshotAlgorithmInputSupport<?> support = currentAlgorithmInputSupport();
        if (support == null || owner.currentSubController == null || owner.currentSubController.isRunning()) return;
        support.useCurrentStructureAsAlgorithmInput();
        if (owner.activeDefinition != null) selectedSnapshotIds.remove(owner.activeDefinition.id());
        if (!owner.isStructurePageVisible()) owner.currentSubController.showAlgorithmState();
        refreshAlgorithmInputSource();
        refreshCards();
        owner.refreshExecutionPresentation();
        if (logSelection) owner.appendSystemLog(I18N.text("message.snapshot.input_current", ""));
    }

    void applySavedSnapshotAlgorithmInput(StructureSnapshot<?> snapshot, boolean logSelection) {
        SnapshotAlgorithmInputSupport<?> support = currentAlgorithmInputSupport();
        if (support == null || snapshot == null || owner.currentSubController == null
                || owner.currentSubController.isRunning()) return;
        selectedSnapshotIds.put(snapshot.moduleId(), snapshot.id());
        try {
            useSnapshotAsAlgorithmInputUnchecked(support, snapshot);
        } catch (RuntimeException exception) {
            owner.appendSystemLog(I18N.text("message.snapshot.input_failed"));
            return;
        }
        if (!owner.isStructurePageVisible()) owner.currentSubController.showAlgorithmState();
        refreshAlgorithmInputSource();
        refreshCards();
        owner.refreshExecutionPresentation();
        if (logSelection) owner.appendSystemLog(I18N.text(
                "message.snapshot.input_saved", shortSnapshotId(snapshot)));
    }

    void useCurrentStructureInput() {
        applyCurrentStructureAlgorithmInput(true);
    }

    void useLatestSnapshotInput() {
        if (owner.activeDefinition == null || owner.currentSubController == null
                || owner.currentSubController.isRunning()) return;
        StructureSnapshot<?> snapshot = selectedSavedSnapshot(true);
        if (snapshot == null) {
            refreshAlgorithmInputSource();
            return;
        }
        applySavedSnapshotAlgorithmInput(snapshot, true);
    }

    void syncSnapshotSelectionFromAlgorithmInput() {
        if (owner.activeDefinition == null || workspace == null) return;
        SnapshotAlgorithmInputSupport<?> support = currentAlgorithmInputSupport();
        workspace.syncSelectedInput(owner.activeDefinition.id(),
                support == null ? null : support.algorithmInputSnapshotId());
    }

    void refreshAlgorithmInputSource() {
        if (workspace == null) return;
        workspace.renderInputSource(owner.activeDefinition == null ? null : owner.activeDefinition.id());
    }

    StructureSnapshotSupport<?> currentSnapshotSupport() {
        if (owner.currentSubController instanceof StructureSnapshotSupport<?> support) return support;
        return null;
    }

    SnapshotAlgorithmInputSupport<?> currentAlgorithmInputSupport() {
        if (owner.currentSubController instanceof SnapshotAlgorithmInputSupport<?> support) return support;
        return null;
    }

    @SuppressWarnings("unchecked")
    private void useSnapshotAsAlgorithmInputUnchecked(
            SnapshotAlgorithmInputSupport<?> support, StructureSnapshot<?> snapshot) {
        SnapshotAlgorithmInputSupport<Object> typedSupport =
                (SnapshotAlgorithmInputSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        typedSupport.useSnapshotAsAlgorithmInput(typedSnapshot);
    }

    @SuppressWarnings("unchecked")
    private void previewSnapshotUnchecked(
            StructureSnapshotSupport<?> support, StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<Object> typedSupport =
                (StructureSnapshotSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        typedSupport.previewStructureSnapshot(typedSnapshot);
    }

    void saveStructureSnapshot() {
        if (owner.currentSubController == null || owner.currentSubController.isRunning()) return;
        StructureSnapshotSupport<?> support = currentSnapshotSupport();
        if (support == null || owner.activeDefinition == null) return;
        if (owner.currentSubController instanceof HashRuntimeTypeSupport hash) {
            Class<?> unsupported = !ValueAdapters.canReplay(hash.runtimeKeyType())
                    ? hash.runtimeKeyType()
                    : !ValueAdapters.canReplay(hash.runtimeHashValueType())
                            ? hash.runtimeHashValueType() : null;
            if (unsupported != null) {
                owner.appendStructureSystemLog(I18N.text(
                        "message.value_type.replay_unsupported", unsupported.getName()));
                return;
            }
        }
        if (owner.currentSubController instanceof RuntimeValueTypeSupport typed
                && !ValueAdapters.canReplay(typed.runtimeValueType())
                && !(owner.currentSubController instanceof GraphController
                     && com.majortom.algorithms.core.metadata.ValueMetadata
                        .describe(typed.runtimeValueType()).immutable())) {
            owner.appendStructureSystemLog(I18N.text("message.value_type.replay_unsupported",
                    typed.runtimeValueType().getName()));
            return;
        }
        StructureSnapshot<?> snapshot = support.captureStructureSnapshot();
        store.save(snapshot);
        selectedSnapshotIds.put(snapshot.moduleId(), snapshot.id());
        owner.currentSubController.recordAuxiliaryEvent(
                "snapshot-created", new SnapshotLifecycleEvent.Created(snapshot.id(), snapshot.moduleId()));
        refreshCards();
        refreshAlgorithmInputSource();
        owner.appendStructureSystemLog(I18N.text("message.snapshot.saved", shortSnapshotId(snapshot)));
    }

    void restoreSnapshot(StructureSnapshot<?> snapshot) {
        if (owner.currentSubController == null || owner.currentSubController.isRunning()) return;
        StructureSnapshotSupport<?> support = currentSnapshotSupport();
        if (support == null || owner.activeDefinition == null
                || !owner.activeDefinition.id().equals(snapshot.moduleId())) return;
        if (workspace == null || !workspace.confirmRestore(snapshot)) return;
        try {
            restoreSnapshotUnchecked(support, snapshot);
            owner.currentSubController.recordAuxiliaryEvent(
                    "snapshot-restored", new SnapshotLifecycleEvent.Restored(snapshot.id(), snapshot.moduleId()));
        } catch (RuntimeException exception) {
            owner.appendStructureSystemLog(I18N.text("message.snapshot.restore_failed"));
            return;
        }
        if (owner.isStructurePageVisible()) {
            owner.structureSnapshotPreviewActive = false;
            selectedSnapshotIds.remove(owner.activeDefinition.id());
        }
        refreshCards();
        refreshAlgorithmInputSource();
        owner.refreshStructureSummary();
        owner.clearStructureSelection();
        updateActionState();
        owner.updateWorkspaceInteractionState();
        owner.appendStructureSystemLog(I18N.text("message.snapshot.restored", shortSnapshotId(snapshot)));
    }

    @SuppressWarnings("unchecked")
    private void restoreSnapshotUnchecked(
            StructureSnapshotSupport<?> support, StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<Object> typedSupport =
                (StructureSnapshotSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        typedSupport.restoreStructureSnapshot(typedSnapshot);
    }

    @SuppressWarnings("unchecked")
    String describeSnapshot(StructureSnapshotSupport<?> support, StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<Object> typedSupport =
                (StructureSnapshotSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        return typedSupport.describeStructureSnapshot(typedSnapshot.state());
    }

    String formatSnapshotTime(StructureSnapshot<?> snapshot) {
        return SNAPSHOT_TIME_FORMATTER.format(snapshot.createdAt().atZone(ZoneId.systemDefault()));
    }

    String shortSnapshotId(StructureSnapshot<?> snapshot) {
        String id = snapshot.id();
        return id.substring(0, Math.min(8, id.length()));
    }

    void updateActionState() {
        if (owner.saveSnapshotBtn == null) return;
        owner.saveSnapshotBtn.setDisable(owner.currentSubController == null
                || owner.currentSubController.isRunning() || currentSnapshotSupport() == null
                || owner.structureSnapshotPreviewActive);
    }

    void refreshSnapshotPreviewPresentation() {
        boolean visible = owner.isStructurePageVisible() && owner.structureSnapshotPreviewActive;
        StructureSnapshot<?> snapshot = null;
        if (visible) {
            snapshot = selectedSavedSnapshot(false);
            if (snapshot == null) {
                visible = false;
                owner.structureSnapshotPreviewActive = false;
            }
        }
        if (owner.structureSnapshotPreviewBadge != null) {
            owner.structureSnapshotPreviewBadge.setManaged(visible);
            owner.structureSnapshotPreviewBadge.setVisible(visible);
        }
        if (owner.snapshotPreviewNotice != null) {
            owner.snapshotPreviewNotice.setManaged(visible);
            owner.snapshotPreviewNotice.setVisible(visible);
        }
        if (owner.snapshotPreviewRestoreBtn != null) owner.snapshotPreviewRestoreBtn.setDisable(!visible);
        if (owner.structureLiveLabel != null) {
            owner.structureLiveLabel.setText(I18N.text(visible
                    ? "label.workspace.structure.preview" : "label.workspace.structure.live"));
        }
        String snapshotId = snapshot == null ? ""
                : I18N.text("label.workspace.snapshot.preview_id", shortSnapshotId(snapshot));
        if (owner.structureSnapshotPreviewIdLabel != null) owner.structureSnapshotPreviewIdLabel.setText(snapshotId);
        if (owner.snapshotPreviewNoticeIdLabel != null) owner.snapshotPreviewNoticeIdLabel.setText(snapshotId);
    }

    void restoreSelectedPreviewSnapshot() {
        if (!owner.structureSnapshotPreviewActive) return;
        StructureSnapshot<?> snapshot = selectedSavedSnapshot(false);
        if (snapshot == null) return;
        restoreSnapshot(snapshot);
        owner.updateWorkspaceInteractionState();
    }

    @SuppressWarnings("unchecked")
    String snapshotPrimaryCount(StructureSnapshotSupport<?> support, StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<Object> typedSupport =
                (StructureSnapshotSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        return typedSupport.snapshotPrimaryCount(typedSnapshot.state());
    }

    @SuppressWarnings("unchecked")
    String snapshotSecondaryCount(StructureSnapshotSupport<?> support, StructureSnapshot<?> snapshot) {
        StructureSnapshotSupport<Object> typedSupport =
                (StructureSnapshotSupport<Object>) support;
        StructureSnapshot<Object> typedSnapshot = (StructureSnapshot<Object>) snapshot;
        return typedSupport.snapshotSecondaryCount(typedSnapshot.state());
    }

    void discardSnapshotsForChangedValueType(String moduleId) {
        store.clear(moduleId);
        selectedSnapshotIds.remove(moduleId);
        owner.clearStructureSelection();
    }
}
