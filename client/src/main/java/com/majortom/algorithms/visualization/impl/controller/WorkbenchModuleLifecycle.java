package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.visualization.BaseController;
import com.majortom.algorithms.visualization.BaseVisualizer;
import com.majortom.algorithms.visualization.WorkbenchControls;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.layout.WorkbenchFormLayout;
import com.majortom.algorithms.visualization.module.AlgorithmSelectionSupport;
import com.majortom.algorithms.visualization.module.WorkbenchModuleDefinition;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import com.majortom.algorithms.visualization.structure.HashRuntimeTypeSupport;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Owns module construction, workspace mode transitions and visualizer mounting.
 * The FXML controller keeps only the public handlers and delegates lifecycle
 * work here, which makes mount order and stale-render checks explicit in one place.
 */
final class WorkbenchModuleLifecycle {
    private final MainController owner;

    WorkbenchModuleLifecycle(MainController owner) {
        this.owner = owner;
    }

    void setupWorkspaceMode() {
        setWorkspaceMode(true);
    }

    void selectStructureWorkspace() {
        setWorkspaceMode(true);
    }

    void selectAlgorithmWorkspace() {
        if (owner.activeDefinition == null || owner.currentSubController == null) return;

        AlgorithmTypeSignature currentSignature =
                owner.selectedAlgorithmTypeSignature(owner.activeDefinition.id());
        if (currentSignature != null
                && !StructureIds.GRAPH.equals(owner.activeDefinition.id())
                && currentSignature.types().stream().anyMatch(type -> !ValueAdapters.canReplay(type))) {
            Class<?> unsupported = currentSignature.types().stream()
                    .filter(type -> !ValueAdapters.canReplay(type))
                    .findFirst().orElse(currentSignature.primaryType());
            owner.appendSystemLog(I18N.text(
                    "message.value_type.replay_unsupported", unsupported.getName()));
            return;
        }

        List<AlgorithmNavigationItem> available =
                owner.algorithmNavigationItems(owner.activeDefinition.id());
        if (available.isEmpty()) {
            AlgorithmTypeSignature candidate =
                    owner.firstAvailableAlgorithmSignature(owner.activeDefinition.id());
            if (candidate != null && !candidate.equals(currentSignature)
                    && !owner.currentSubController.isRunning()
                    && !owner.structureSnapshotPreviewActive
                    && owner.confirmTypeSignatureChange(candidate)) {
                try {
                    if (owner.currentSubController instanceof HashRuntimeTypeSupport hash) {
                        if (candidate.arity() != 2
                                || !hash.supportedKeyTypes().contains(candidate.type(0))
                                || !hash.supportedHashValueTypes().contains(candidate.type(1))) return;
                        hash.setRuntimeTypes(candidate.type(0), candidate.type(1));
                    } else if (owner.currentSubController instanceof RuntimeValueTypeSupport typed) {
                        if (candidate.arity() != 1
                                || !typed.supportedValueTypes().contains(candidate.primaryType())) return;
                        typed.setRuntimeValueType(candidate.primaryType());
                    } else return;
                    owner.commitSelectedAlgorithmTypeSignature(owner.activeDefinition.id(), candidate);
                    owner.discardSnapshotsForChangedValueType(owner.activeDefinition.id());
                    owner.refreshAfterValueTypeChange();
                    available = owner.algorithmNavigationItems(owner.activeDefinition.id());
                } catch (RuntimeException failure) {
                    owner.appendSystemLog(failure.getMessage());
                    owner.refreshValueTypeSelectors();
                }
            }
        }
        if (available.isEmpty()
                || !(owner.currentSubController instanceof AlgorithmSelectionSupport support)) return;
        String targetAlgorithm = available.stream()
                .map(AlgorithmNavigationItem::id)
                .filter(id -> java.util.Objects.equals(id, owner.selectedAlgorithmId))
                .findFirst().orElse(available.getFirst().id());
        if (!support.selectAlgorithm(targetAlgorithm)) return;
        syncAlgorithmSelectionFromController();
        setWorkspaceMode(MainController.WorkspaceMode.ALGORITHM);
        owner.refreshUiFramework();
    }

    void selectPracticeWorkspace() {
        setWorkspaceMode(MainController.WorkspaceMode.PRACTICE);
    }

    void setWorkspaceMode(boolean structure) {
        setWorkspaceMode(structure
                ? MainController.WorkspaceMode.STRUCTURE : MainController.WorkspaceMode.ALGORITHM);
    }

    void setWorkspaceMode(MainController.WorkspaceMode mode) {
        owner.workspaceMode = mode;
        ++owner.workspaceRenderRevision;
        boolean structure = mode == MainController.WorkspaceMode.STRUCTURE;
        boolean algorithm = mode == MainController.WorkspaceMode.ALGORITHM;
        boolean practice = mode == MainController.WorkspaceMode.PRACTICE;

        owner.familyNavigator.setManaged(!practice);
        owner.familyNavigator.setVisible(!practice);
        owner.updateFamilyNavigatorAvailability();
        owner.structureWorkspaceBtn.pseudoClassStateChanged(MainController.SELECTED, structure);
        owner.algorithmWorkspaceBtn.pseudoClassStateChanged(MainController.SELECTED, algorithm);
        owner.practiceWorkspaceBtn.pseudoClassStateChanged(MainController.SELECTED, practice);
        owner.structureWorkspacePane.pseudoClassStateChanged(MainController.WORKSPACE_FOCUS, structure);
        owner.algorithmWorkspacePane.pseudoClassStateChanged(MainController.WORKSPACE_FOCUS, algorithm);
        owner.practiceWorkspacePane.pseudoClassStateChanged(MainController.WORKSPACE_FOCUS, practice);
        owner.setPageVisibility(owner.structureWorkspacePane, structure);
        owner.setPageVisibility(owner.algorithmWorkspacePane, algorithm);
        owner.setPageVisibility(owner.practiceWorkspacePane, practice);
        refreshExecutionDockVisibility(!algorithm);
        if (!practice) attachVisualizer(structure);
        owner.structureSnapshotPreviewActive = false;
        setStructureSelectionEnabled(structure);
        if (structure && owner.currentSubController != null) {
            if (owner.activeDefinition != null) {
                owner.snapshotActions.selectedSnapshotIds().remove(owner.activeDefinition.id());
            }
            owner.clearStructureSelection();
            showWorkspaceStateWhenReady(MainController.WorkspaceMode.STRUCTURE);
        }
        if (algorithm && owner.currentSubController != null) {
            owner.syncSnapshotSelectionFromAlgorithmInput();
            showWorkspaceStateWhenReady(MainController.WorkspaceMode.ALGORITHM);
        }
        owner.refreshSnapshotCards();
        owner.refreshAlgorithmInputSource();
        owner.updateWorkspaceInteractionState();
        owner.refreshExecutionPresentation();
        if (practice) owner.practiceWorkspacePane.requestFocus();
        else if (structure) owner.structureWorkspacePane.requestFocus();
        else owner.algorithmWorkspacePane.requestFocus();
    }

    private void setStructureSelectionEnabled(boolean structure) {
        if (owner.currentSubController instanceof TreeController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof ArrayController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof StringController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof MazeController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof GraphController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof LinkedListController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof LinearStructureController controller)
            controller.setStructureSelectionEnabled(structure);
        if (owner.currentSubController instanceof HashTableController controller)
            controller.setStructureSelectionEnabled(structure);
    }

    void switchToModule(WorkbenchModuleDefinition definition) {
        switchToModule(definition, MainController.WorkspaceMode.STRUCTURE, null);
    }

    void switchToModule(WorkbenchModuleDefinition definition,
            MainController.WorkspaceMode requestedMode, String preferredAlgorithmId) {
        // Prepare the next controller off-screen. Nothing reveals a visualizer
        // until the target workspace and algorithm selection are final.
        BaseController<?> nextController = null;
        HBox preparedControls = new HBox();
        String previousTypeSelection = owner.typeSelection.selectedValueTypeIfCommitted(definition.id());
        String previousHashKeyType = owner.typeSelection.selectedHashKeyType();
        String previousHashValueType = owner.typeSelection.selectedHashValueType();
        try {
            if (requestedMode == MainController.WorkspaceMode.ALGORITHM) {
                AlgorithmTypeSignature currentSignature =
                        owner.selectedAlgorithmTypeSignature(definition.id());
                boolean matching = currentSignature != null
                        && !(StructureIds.GRAPH.equals(definition.id())
                            ? AlgorithmCatalog.graphAlgorithms(currentSignature.primaryType()).isEmpty()
                            : AlgorithmCatalog.forWorkbenchModule(definition.id(), currentSignature).isEmpty());
                if (!matching) {
                    AlgorithmTypeSignature targetSignature =
                            owner.firstAvailableAlgorithmSignature(definition.id());
                    if (targetSignature != null) {
                        owner.commitSelectedAlgorithmTypeSignature(definition.id(), targetSignature);
                    }
                }
            }
            nextController = definition.controllerFactory().get();
            owner.configureRuntimeValueType(definition.id(), nextController);
            nextController.setupCustomControls(preparedControls);
        } catch (RuntimeException failure) {
            owner.typeSelection.restoreSelection(definition.id(), previousTypeSelection,
                    previousHashKeyType, previousHashValueType);
            if (nextController != null) nextController.dispatchVisualizerDetached();
            Throwable cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            owner.appendSystemLog(I18N.text("message.error.module_load",
                    owner.familyName(definition.id()), cause.toString()));
            return;
        }

        owner.moduleTransitionInProgress = true;
        try {
            owner.activeDefinition = definition;
            owner.selectedAlgorithmId = null;
            owner.structureSnapshotPreviewActive = false;
            owner.clearStructureSelection();
            loadSubController(nextController, preparedControls);
            owner.refreshValueTypeSelectors();
            owner.rebuildAlgorithmMenu();

            MainController.WorkspaceMode finalMode = requestedMode;
            if (requestedMode == MainController.WorkspaceMode.ALGORITHM) {
                List<AlgorithmNavigationItem> available =
                        owner.algorithmNavigationItems(definition.id());
                if (available.isEmpty()
                        || !(owner.currentSubController instanceof AlgorithmSelectionSupport support)) {
                    finalMode = MainController.WorkspaceMode.STRUCTURE;
                } else {
                    String targetAlgorithm = available.stream()
                            .map(AlgorithmNavigationItem::id)
                            .filter(id -> java.util.Objects.equals(id, preferredAlgorithmId))
                            .findFirst().orElse(available.getFirst().id());
                    if (!support.selectAlgorithm(targetAlgorithm)) {
                        finalMode = MainController.WorkspaceMode.STRUCTURE;
                    }
                }
            }
            owner.syncAlgorithmSelectionFromController();
            owner.updateAlgorithmWorkspaceAvailability(definition.id());
            owner.refreshWorkspaceContext();
            setWorkspaceMode(finalMode);
            BaseController<?> mountedController = owner.currentSubController;
            awaitVisualizerReady().thenCompose(ignored -> {
                if (owner.currentSubController != mountedController) {
                    return CompletableFuture.completedFuture(null);
                }
                return mountedController.dispatchVisualizerAttached();
            }).whenComplete((ignored, failure) -> {
                if (failure != null) {
                    com.majortom.algorithms.visualization.render.fx.FxDispatch.execute(() ->
                            owner.appendSystemLog("Visualizer attachment failed: " + failure));
                }
            });
            owner.refreshPauseText();
            owner.refreshExecutionPresentation();
            owner.updateWorkspaceInteractionState();
            owner.refreshUiFramework();
            owner.syncFamilyNavigatorSelection();
        } finally {
            owner.moduleTransitionInProgress = false;
        }
    }

    void updateAlgorithmWorkspaceAvailability(String moduleId) {
        boolean available = !owner.algorithmNavigationItems(moduleId).isEmpty();
        if (!available && !owner.moduleTransitionInProgress
                && owner.workspaceMode == MainController.WorkspaceMode.ALGORITHM) {
            setWorkspaceMode(MainController.WorkspaceMode.STRUCTURE);
        }
        refreshExecutionDockVisibility(owner.isStructurePageVisible());
        owner.updateWorkspaceInteractionState();
    }

    void updateFamilyNavigatorAvailability() {
        if (owner.moduleNavigation != null) owner.moduleNavigation.updateAvailability(
                owner.workspaceMode == MainController.WorkspaceMode.ALGORITHM,
                owner.currentSubController != null && owner.currentSubController.isRunning(),
                owner::hasAlgorithmForAnySupportedType);
    }

    void updateWorkspaceInteractionState() {
        boolean running = owner.currentSubController != null && owner.currentSubController.isRunning();
        boolean algorithmAvailable = owner.activeDefinition != null
                && (owner.hasAlgorithmForAnySupportedType(owner.activeDefinition.id())
                    || !owner.algorithmNavigationItems(owner.activeDefinition.id()).isEmpty());
        owner.structureWorkspaceBtn.setDisable(running);
        owner.algorithmWorkspaceBtn.setDisable(running || !algorithmAvailable);
        owner.practiceWorkspaceBtn.setDisable(running);
        updateFamilyNavigatorAvailability();
        if (owner.structureControlsHost != null)
            owner.structureControlsHost.setDisable(running || owner.structureSnapshotPreviewActive);
        if (owner.valueTypeBox != null)
            owner.valueTypeBox.setDisable(running || owner.structureSnapshotPreviewActive);
        if (owner.structureKindHost != null)
            owner.structureKindHost.setDisable(running || owner.structureSnapshotPreviewActive);
        owner.refreshValueTypeSelectors();
        owner.refreshSnapshotPreviewPresentation();
    }

    private void refreshExecutionDockVisibility(boolean structureMode) {
        if (owner.bottomDock == null) return;
        boolean algorithmAvailable = owner.activeDefinition != null
                && !owner.algorithmNavigationItems(owner.activeDefinition.id()).isEmpty();
        boolean visible = !structureMode && algorithmAvailable;
        owner.setPageVisibility(owner.bottomDock, visible);
        owner.bottomDock.setDisable(!visible);
    }

    void syncAlgorithmSelectionFromController() {
        String algorithmId = null;
        if (owner.currentSubController instanceof AlgorithmSelectionSupport support) {
            algorithmId = support.selectedAlgorithmId();
        }
        handleAlgorithmSelectionChanged(algorithmId);
    }

    void handleAlgorithmSelectionChanged(String algorithmId) {
        owner.selectedAlgorithmId = algorithmId;
        if (owner.currentSubController != null) owner.currentSubController.activateAlgorithmLog(algorithmId);
        owner.rebuildAlgorithmMenu();
        owner.syncFamilyNavigatorSelection();
        if (owner.activeDefinition != null) updateAlgorithmWorkspaceAvailability(owner.activeDefinition.id());
    }

    private void loadSubController(BaseController<?> newController, HBox preparedControls) {
        detachCurrentController();
        owner.visualizationContainer.getChildren().clear();
        owner.structureControlsHost.getChildren().clear();
        owner.structureKindHost.getChildren().clear();
        owner.algorithmControlsHost.getChildren().clear();
        owner.customControlBox.getChildren().clear();
        newController.setUIReferences(new WorkbenchControls(
                owner.statsLabel, owner.logView, owner.structureLogView,
                owner.logChannelStore, owner.delaySlider, owner.timelineSlider,
                owner.customControlBox, owner.startBtn, owner.pauseBtn, owner.resetBtn,
                owner.replayBtn, owner.stepBackwardBtn, owner.stepForwardBtn,
                owner.exportBtn, owner.compareBtn, owner::refreshRunSummary));
        owner.currentSubController = newController;
        owner.telemetryPresentation.resetContext();
        if (owner.currentSubController.getVisualizer() != null) {
            owner.bindMemoryPresentationCursor(owner.currentSubController.getVisualizer().sessionId());
        }
        owner.currentSubController.pausedProperty().addListener((observable, oldValue, newValue) -> {
            owner.refreshPauseText();
            owner.refreshExecutionPresentation();
        });
        owner.currentSubController.runningProperty().addListener((observable, oldValue, newValue) -> {
            owner.updateSnapshotActionState();
            owner.updateWorkspaceInteractionState();
            owner.refreshExecutionPresentation();
        });
        owner.currentSubController.presentationEventProperty().addListener(
                (observable, oldValue, newValue) -> owner.refreshExecutionPresentation());
        List<Node> preparedNodes = List.copyOf(preparedControls.getChildren());
        preparedControls.getChildren().clear();
        owner.customControlBox.getChildren().setAll(preparedNodes);
        distributeModuleControls();
        WorkbenchFormLayout.bindRefreshRequester(owner.rootPane, owner::refreshUiFramework);
        owner.wireAlgorithmSelection();
        owner.wireStructureSelection();
        owner.structureRevisionListener = (observable, oldValue, newValue) -> {
            if (owner.isStructurePageVisible()) {
                owner.structureSnapshotPreviewActive = false;
                if (owner.activeDefinition != null) {
                    owner.snapshotActions.selectedSnapshotIds().remove(owner.activeDefinition.id());
                }
            }
            owner.telemetryPresentation.resetContext();
            owner.refreshSnapshotCards();
            owner.refreshStructureSummary();
            if (owner.currentSubController instanceof GraphController) {
                owner.refreshValueTypeSelectors();
                owner.rebuildAlgorithmMenu();
            }
            owner.updateWorkspaceInteractionState();
        };
        owner.currentSubController.structureRevisionProperty().addListener(owner.structureRevisionListener);
        owner.refreshRunSummary();
    }

    private void detachCurrentController() {
        if (owner.currentSubController == null) return;
        SnapshotAlgorithmInputSupport<?> inputSupport = owner.currentAlgorithmInputSupport();
        if (inputSupport != null) inputSupport.setAlgorithmInputSourceListener(null);
        owner.telemetryPresentation.resetContext();
        if (owner.structureRevisionListener != null) {
            owner.currentSubController.structureRevisionProperty().removeListener(owner.structureRevisionListener);
            owner.structureRevisionListener = null;
        }
        BaseVisualizer<?> previousVisualizer = owner.currentSubController.getVisualizer();
        if (previousVisualizer != null) {
            previousVisualizer.prefWidthProperty().unbind();
            previousVisualizer.prefHeightProperty().unbind();
            owner.visualizationContainer.getChildren().remove(previousVisualizer);
            owner.structurePreviewViewport.getChildren().remove(previousVisualizer);
        }
        owner.currentSubController.dispatchVisualizerDetached();
        owner.currentSubController = null;
    }

    private void attachVisualizer(boolean structurePage) {
        if (owner.currentSubController == null || owner.currentSubController.getVisualizer() == null) return;
        BaseVisualizer<?> visualizer = owner.currentSubController.getVisualizer();
        StackPane target = structurePage ? owner.structurePreviewViewport : owner.visualizationContainer;
        boolean changedHost = visualizer.getParent() != target;
        if (changedHost) {
            visualizer.prefWidthProperty().unbind();
            visualizer.prefHeightProperty().unbind();
            owner.visualizationContainer.getChildren().remove(visualizer);
            owner.structurePreviewViewport.getChildren().remove(visualizer);
            target.getChildren().add(0, visualizer);
        }
        visualizer.setMinSize(0, 0);
        visualizer.setPrefSize(0, 0);
        visualizer.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        if (owner.structurePreviewEmpty != null) {
            owner.structurePreviewEmpty.setVisible(!structurePage);
            owner.structurePreviewEmpty.setManaged(!structurePage);
        }
        if (changedHost && owner.uiRenderCoordinator != null) {
            owner.visualizerPreparation = owner.uiRenderCoordinator.requestMountedContent();
        }
    }

    private CompletionStage<Void> awaitVisualizerReady() {
        if (owner.rootPane.getScene() != null) {
            return owner.visualizerPreparation.thenCompose(ignored ->
                    com.majortom.algorithms.visualization.render.fx.FxDispatch.executor().awaitPulse());
        }
        CompletableFuture<Void> sceneReady = new CompletableFuture<>();
        ChangeListener<Scene> listener = new ChangeListener<>() {
            @Override public void changed(javafx.beans.value.ObservableValue<? extends Scene> source,
                    Scene previous, Scene next) {
                if (next == null) return;
                owner.rootPane.sceneProperty().removeListener(this);
                sceneReady.complete(null);
            }
        };
        owner.rootPane.sceneProperty().addListener(listener);
        if (owner.rootPane.getScene() != null) {
            owner.rootPane.sceneProperty().removeListener(listener);
            sceneReady.complete(null);
        }
        return sceneReady.thenCompose(ignored -> owner.uiRenderCoordinator == null
                ? CompletableFuture.completedFuture(null)
                : owner.uiRenderCoordinator.requestMountedContent())
                .thenCompose(ignored ->
                        com.majortom.algorithms.visualization.render.fx.FxDispatch.executor().awaitPulse());
    }

    private void showWorkspaceStateWhenReady(MainController.WorkspaceMode targetMode) {
        BaseController<?> requestedController = owner.currentSubController;
        long requestedRevision = owner.workspaceRenderRevision;
        if (requestedController == null) return;
        awaitVisualizerReady().whenComplete((ignored, failure) ->
                com.majortom.algorithms.visualization.render.fx.FxDispatch.execute(() -> {
                    if (failure != null) {
                        owner.appendSystemLog("Workspace preparation failed: " + failure);
                        return;
                    }
                    if (owner.workspaceRenderRevision != requestedRevision
                            || owner.currentSubController != requestedController
                            || owner.workspaceMode != targetMode) return;
                    if (targetMode == MainController.WorkspaceMode.STRUCTURE)
                        requestedController.showStructureState();
                    else if (targetMode == MainController.WorkspaceMode.ALGORITHM)
                        requestedController.showAlgorithmState();
                }));
    }

    private void distributeModuleControls() {
        if (owner.customControlBox.getChildren().isEmpty()) return;
        Node modulePanel = owner.customControlBox.getChildren().getFirst();
        owner.customControlBox.getChildren().clear();
        if (!(modulePanel instanceof Pane pane)) {
            owner.structureControlsHost.getChildren().add(modulePanel);
            stretchControls(owner.structureControlsHost);
            return;
        }
        List<Node> sections = List.copyOf(pane.getChildren());
        pane.getChildren().clear();
        if (sections.isEmpty()) owner.structureControlsHost.getChildren().add(modulePanel);
        for (Node section : sections) {
            VBox target;
            if (isAlgorithmSection(section)) target = owner.algorithmControlsHost;
            else if (owner.structureKindHost.getChildren().isEmpty()
                    && section.getStyleClass().contains("structure-section")
                    && !section.getStyleClass().contains("operation-section")) target = owner.structureKindHost;
            else target = owner.structureControlsHost;
            target.getChildren().add(section);
        }
        stretchControls(owner.structureControlsHost);
        stretchControls(owner.algorithmControlsHost);
        stretchControls(owner.structureKindHost);
    }

    private boolean isAlgorithmSection(Node section) {
        return section.getStyleClass().contains("algorithm-section")
                || section.getStyleClass().contains("execution-section");
    }

    private void stretchControls(VBox host) {
        for (Node child : host.getChildren()) {
            VBox.setVgrow(child, Priority.NEVER);
            if (child instanceof Region region) region.setMaxWidth(Double.MAX_VALUE);
        }
    }
}
