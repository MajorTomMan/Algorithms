package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.visualization.render.fx.FxDispatch;

import com.majortom.algorithms.algorithm.discovery.ComponentDiscovery;
import com.majortom.algorithms.core.registry.ComponentRegistry;
import com.majortom.algorithms.practice.runtime.PracticeProblemRegistry;
import com.majortom.algorithms.practice.runtime.model.ProblemDescriptor;
import com.majortom.algorithms.utils.EffectUtils;
import com.majortom.algorithms.visualization.BaseController;
import com.majortom.algorithms.visualization.BaseVisualizer;
import com.majortom.algorithms.visualization.WorkbenchControls;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.module.WorkbenchModuleDefinition;
import com.majortom.algorithms.visualization.module.AlgorithmSelectionSupport;
import com.majortom.algorithms.visualization.module.WorkbenchModules;
import com.majortom.algorithms.visualization.logging.LogChannelId;
import com.majortom.algorithms.visualization.logging.LogChannelStore;
import com.majortom.algorithms.visualization.metrics.MetricItem;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewModel;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewText;
import com.majortom.algorithms.visualization.layout.WorkbenchFormLayout;
import com.majortom.algorithms.visualization.layout.WorkbenchUiFramework;
import com.majortom.algorithms.core.domain.execution.RunCompletedEvent;
import com.majortom.algorithms.core.metadata.StructureModule;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.core.event.algorithm.AlgorithmEvent;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import com.majortom.algorithms.visualization.render.api.ContentStyleSnapshot;
import com.majortom.algorithms.visualization.render.api.RenderSessionId;
import com.majortom.algorithms.visualization.render.presentation.metrics.FxRuntimeOverviewRenderer;
import com.majortom.algorithms.visualization.render.runtime.RenderContext;
import com.majortom.algorithms.visualization.render.runtime.RenderRuntime;
import com.majortom.algorithms.visualization.render.runtime.UiRenderCoordinator;
import com.majortom.algorithms.visualization.settings.FontSettings;
import com.majortom.algorithms.visualization.settings.FontSettingsService;
import javafx.css.PseudoClass;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.net.URL;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * 整个 JavaFX Workbench 的顶层协调器，不拥有各数据结构的领域算法。
 *
 * <p>Structure 与 Algorithm 是同一工作区的两种模式：
 * Structure 模式修改当前真实结构并可保存快照；
 * Algorithm 模式使用当前或已保存快照的隔离副本运行，
 * 不因播放、回退或初始化而偷偷覆写用户正在编辑的原结构。
 *
 * <p>组件发现由 ComponentDiscovery/ComponentRegistry 提供；
 * 模块级控制器负责实际结构操作和算法启动；BaseController
 * 持有运行会话、事件历史与回放控制。渲染由 RenderRuntime 管理，
 * 本类只协调 UI 布局、模块切换、类型菜单与工作区生命周期。
 *
 * <p><b>修改影响：</b>类型选择应同时考虑 ValueAdapters、@ValueType、
 * WorkbenchValueTypeCatalog 与各模块 supportedValueTypes；
 * 不能仅修改一个 ComboBox 就宣称某种业务实体已被算法支持。
 */
public class MainController extends WorkbenchViewBindings implements Initializable {

    static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");
    static final PseudoClass WORKSPACE_FOCUS = PseudoClass.getPseudoClass("workspace-focus");
    private static final ComponentRegistry COMPONENTS = ComponentDiscovery.discover();
    // Types are queried when menus refresh so developer registrations are visible.
    private static final FontSettingsService FONT_SETTINGS_SERVICE = new FontSettingsService();
    private static final PracticeProblemRegistry PRACTICE_PROBLEMS =
            PracticeProblemRegistry.discover("com.majortom.algorithms");
    private final RenderContext renderContext = RenderRuntime.context();
    final List<WorkbenchModuleDefinition> moduleDefinitions = WorkbenchModules.available(COMPONENTS, renderContext);
    final LogChannelStore logChannelStore = new LogChannelStore();
    /** Snapshot-card selection is independent from restore and algorithm execution. Null means live/current. */
    private FontSettings appliedFontSettings;
    private FontSettingsPanel fontSettingsPanel;
    BaseController<?> currentSubController;
    WorkbenchModuleDefinition activeDefinition;
    javafx.beans.value.ChangeListener<Number> structureRevisionListener;
    String selectedAlgorithmId;
    WorkspaceMode workspaceMode = WorkspaceMode.STRUCTURE;
    boolean moduleTransitionInProgress;
    WorkbenchUiFramework uiFramework;
    UiRenderCoordinator uiRenderCoordinator;
    CompletionStage<Void> visualizerPreparation = CompletableFuture.completedFuture(null);
    long workspaceRenderRevision;
    private boolean compactLayout;
    private boolean narrowLayout;
    private boolean structureHistoryExpanded;
    private TimelineMarkerPanel timelinePanel;
    private WorkbenchExecutionPresentation executionPresentation;
    private WorkbenchStructureOverview structureOverview;
    private SelectionInspectorPanel selectionInspector;
    SnapshotWorkspace snapshotWorkspace;
    final WorkbenchSnapshotActions snapshotActions = new WorkbenchSnapshotActions(this);
    private final WorkbenchModuleLifecycle moduleLifecycle = new WorkbenchModuleLifecycle(this);
    WorkbenchTelemetryPresentation telemetryPresentation;
    ValueTypeSelectionPanel valueTypePanel;
    WorkbenchModuleNavigation moduleNavigation;
    private WorkbenchPlaybackShell playbackShell;
    final WorkbenchTypeSelection typeSelection = new WorkbenchTypeSelection(this, COMPONENTS);
    /** True only while Structure mode is showing a saved snapshot as a read-only preview. */
    boolean structureSnapshotPreviewActive;
    @Override
    public void initialize(URL location, ResourceBundle resources) {
        if (resources != null) {
            I18N.setLocale(resources.getLocale());
        }

        executionPresentation = new WorkbenchExecutionPresentation(this);
        structureOverview = new WorkbenchStructureOverview(this);
        selectionInspector = new SelectionInspectorPanel(
                structureSelectionOverlay, algorithmSelectionOverlay,
                selectedEntityTitleLabel, selectedEntityHintLabel, selectedNodeIdLabel, selectedNodeValueLabel,
                algorithmSelectedEntityTitleLabel, algorithmSelectedEntityHintLabel,
                algorithmSelectedNodeIdLabel, algorithmSelectedNodeValueLabel, structureInspectorBody,
                this::isStructurePageVisible,
                () -> updateVisualizationObstruction(currentStepOverlay != null && currentStepOverlay.isVisible()));
        snapshotWorkspace = new SnapshotWorkspace(snapshotActions.store(), snapshotActions.selectedSnapshotIds(),
                snapshotCards, inspectorSnapshotCards, snapshotCountLabel,
                structureHistoryCards, structureHistoryCountLabel,
                this::selectCurrentSnapshotCard, this::selectSavedSnapshotCard,
                this::restoreSnapshot, () -> applyCurrentStructureAlgorithmInput(true),
                snapshot -> applySavedSnapshotAlgorithmInput(snapshot, true),
                this::currentAlgorithmInputSupport, this::describeSnapshot,
                this::shortSnapshotId, this::formatSnapshotTime);
        snapshotActions.bindWorkspace(snapshotWorkspace);
        telemetryPresentation = new WorkbenchTelemetryPresentation(RenderRuntime.presentationSurfaces(),
                () -> currentSubController);
        snapshotWorkspace.bindInputControls(currentInputBtn, savedInputBtn);
        setupI18n();
        // Algorithm events are replay/animation inputs, not an additional event inspector UI.
        // Keep the existing FXML controls constructed for legacy controller compatibility.
        algorithmInspectorTabs.getTabs().remove(eventTab);
        algorithmInspectorTabs.getSelectionModel().selectedItemProperty().addListener(
                (observable, before, selected) -> {
                    if (currentSubController == null) return;
                    if (selected == statisticsTab) telemetryPresentation.publishRuntimeOverview(currentSubController.runtimeOverview());
                    else if (selected == memoryTab) telemetryPresentation.publishMemoryPresentations();
                });
        setupSnapshotPreviewPresentation();
        setupFontSettings();
        valueTypePanel = new ValueTypeSelectionPanel(valueTypeBox, algorithmValueTypeBox,
                valueTypeLabel, hashValueTypeLabel, valueTypeSelector, algorithmValueTypeSelector,
                hashValueTypeSelector, this::valueTypeDisplayName);
        valueTypePanel.install(this::changeValueType, this::changeValueType,
                this::changeHashValueType);
        moduleNavigation = new WorkbenchModuleNavigation(moduleDefinitions,
                familyNavigator, this::selectFamily, this::selectedAlgorithmTypeSignature);
        setupModuleMenu();
        setupPracticeWorkspace();
        setupWorkspaceMode();
        playbackShell = new WorkbenchPlaybackShell(
                jumpStartBtn, jumpEndBtn, endExecutionBtn, closeExecutionBtn,
                speed1Btn, speed2Btn, speed4Btn, speed8Btn, speed16Btn,
                delaySlider, timelineStatusLabel, timelineStatusDot,
                () -> currentSubController, this::refreshExecutionPresentation);
        playbackShell.install();
        setupTimelinePresentation();
        telemetryPresentation.installRuntime(structureMetricsGrid, algorithmMetricsSection,
                algorithmMetricsGrid, performanceMetricsGrid,
                new FxRuntimeOverviewRenderer.RunSummaryBindings(
                        runMetric1Title, runMetric1Value, runMetric2Title, runMetric2Value,
                        runMetric3Title, runMetric3Value, runMetric4Title, runMetric4Value));
        telemetryPresentation.installMemory(structureMemoryView, algorithmMemoryView);
        setupGlobalEffects();
        setupLayoutClips();
        setStructureHistoryExpanded(false);
        WorkbenchTheme.apply(rootPane);
        WorkbenchTheme.leftPill(structureWorkspaceBtn);
        WorkbenchTheme.rightPill(practiceWorkspaceBtn);
        setupUiFramework();

        if (!moduleDefinitions.isEmpty()) {
            switchToModule(moduleDefinitions.getFirst());
        }
        appendSystemLog(I18N.text("message.system.initialized"));
    }

    private void setupI18n() {
        menuTitleLabel.textProperty().bind(I18N.createStringBinding("label.menu.title"));
        valueTypeLabel.textProperty().bind(I18N.createStringBinding("label.value_type"));
        algorithmValueTypeLabel.textProperty().bind(I18N.createStringBinding("label.value_type.element"));
        hashValueTypeLabel.textProperty().bind(I18N.createStringBinding("label.value_type.value"));
        if (fontSettingsBtn != null) {
            fontSettingsBtn.accessibleTextProperty().bind(I18N.createStringBinding("settings.text.open"));
        }
        WorkbenchViewLocalization.bind(this);
        localeListener = (observable, oldValue, newValue) -> {
            if (fontSettingsPanel != null) fontSettingsPanel.hide();
            refreshPauseText();
            if (playbackShell != null) playbackShell.refreshTimelineStatus();
            refreshWorkspaceContext();
            refreshAlgorithmInputSource();
            refreshSnapshotPreviewPresentation();
            refreshValueTypeSelectors();
            refreshStructureSummary();
            refreshExecutionPresentation();
            rebuildTimelineMarkers(); // Locale changes marker tooltips even when events are unchanged.
            telemetryPresentation.publishMemoryPresentations();
            if (uiFramework != null) uiFramework.scheduleRefresh();
            boolean selectionVisible = structureSelectionOverlay != null && structureSelectionOverlay.isVisible();
            if (algorithmSelectionOverlay != null && algorithmSelectionOverlay.isVisible()) {
                selectionVisible = true;
            }
            if (selectionVisible && selectionInspector.hasPresentation()) {
                selectionInspector.refresh();
            } else if (!selectionVisible) {
                clearStructureSelection();
            }
        };
        I18N.localeProperty().addListener(new javafx.beans.value.WeakChangeListener<>(localeListener));
        refreshPauseText();
    }

    void bindMemoryPresentationCursor(RenderSessionId cursorSessionId) {
        telemetryPresentation.bindMemoryPresentationCursor(cursorSessionId);
    }

    private void setupSnapshotPreviewPresentation() {
        if (structureSnapshotPreviewBadge == null) {
            return;
        }
        structureSnapshotPreviewBadge.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
    }

    private void setupFontSettings() {
        if (rootPane == null) {
            return;
        }
        appliedFontSettings = FONT_SETTINGS_SERVICE.load();
        FONT_SETTINGS_SERVICE.apply(rootPane, appliedFontSettings);
        publishContentStyle(appliedFontSettings);
        fontSettingsPanel = new FontSettingsPanel(rootPane, fontSettingsBtn,
                FONT_SETTINGS_SERVICE, this::onFontSettingsApplied);
    }

    private CompletionStage<Void> publishContentStyle(FontSettings settings) {
        if (settings == null) {
            return CompletableFuture.completedFuture(null);
        }
        return RenderRuntime.shared().updateContentStyle(new ContentStyleSnapshot(
                settings.size(), settings.chineseFamily(), settings.englishFamily()));
    }

    @FXML
    private void toggleFontSettings() {
        if (fontSettingsPanel != null) fontSettingsPanel.toggle(appliedFontSettings);
    }

    private void onFontSettingsApplied(FontSettings normalized, Locale selectedLocale) {
        appliedFontSettings = normalized;
        boolean languageChanged = selectedLocale != null
                && !I18N.getLocale().getLanguage().equals(selectedLocale.getLanguage());
        if (languageChanged) {
            I18N.setLocale(selectedLocale);
            appendSystemLog(I18N.text("message.system.language_switched",
                    selectedLocale.getDisplayLanguage(selectedLocale)));
        }
        boolean timelineExpanded = timelineDetailPanel != null && timelineDetailPanel.isVisible();
        setTimelineExpanded(timelineExpanded);
        // One request owns CSS preparation, Workbench layout and structure invalidation.
        uiRenderCoordinator.requestFont(normalized).whenComplete((ignored, failure) -> {
            if (failure != null) FxDispatch.execute(() -> appendSystemLog("Font update failed: " + failure));
        });
    }

    private javafx.beans.value.ChangeListener<Locale> localeListener;

    private void changeHashValueType(ValueTypeOption value) { typeSelection.changeHashValueType(value); }

    private void changeHashType(ValueTypeOption option, boolean keyType) {
        typeSelection.changeHashType(option, keyType);
    }

    /** Both pages commit the same module-scoped element type; execution always uses the committed value. */
    private void changeValueType(ValueTypeOption selected) { typeSelection.changeValueType(selected); }

    void refreshValueTypeSelectors() { typeSelection.refreshValueTypeSelectors(); }

    private String valueTypeDisplayName(String type) { return typeSelection.valueTypeDisplayName(type); }
    boolean hasAlgorithmForAnySupportedType(String id) {
        return typeSelection.hasAlgorithmForAnySupportedType(id);
    }
    private List<String> algorithmAvailableValueTypes(String id) {
        return typeSelection.algorithmAvailableValueTypes(id);
    }
    private List<String> availableValueTypes(String id) { return typeSelection.availableValueTypes(id); }
    private List<ValueTypeOption> valueTypeOptions(List<String> available) {
        return typeSelection.valueTypeOptions(available);
    }
    private String selectedValueType(String id) { return typeSelection.selectedValueType(id); }

    com.majortom.algorithms.core.registry.AlgorithmTypeSignature selectedAlgorithmTypeSignature(
            String moduleId) {
        return typeSelection.selectedAlgorithmTypeSignature(moduleId);
    }

    com.majortom.algorithms.core.registry.AlgorithmTypeSignature firstAvailableAlgorithmSignature(
            String moduleId) {
        return typeSelection.firstAvailableAlgorithmSignature(moduleId);
    }

    void commitSelectedAlgorithmTypeSignature(
            String moduleId, com.majortom.algorithms.core.registry.AlgorithmTypeSignature signature) {
        typeSelection.commitSelectedAlgorithmTypeSignature(moduleId, signature);
    }

    boolean confirmTypeSignatureChange(
            com.majortom.algorithms.core.registry.AlgorithmTypeSignature signature) {
        return typeSelection.confirmTypeSignatureChange(signature);
    }

    /** Saved snapshots for the previous Class<?> must not be selectable after a type change. */
    void discardSnapshotsForChangedValueType(String moduleId) {
        snapshotActions.discardSnapshotsForChangedValueType(moduleId);
    }

    void refreshAfterValueTypeChange() {
        refreshValueTypeSelectors();
        if (activeDefinition == null) {
            return;
        }
        configureRuntimeValueType(activeDefinition.id(), currentSubController);
        refreshAlgorithmInputSource();
        refreshWorkspaceContext();
        refreshStructureSummary();
        refreshSnapshotCards();
        rebuildAlgorithmMenu();
        updateAlgorithmWorkspaceAvailability(activeDefinition.id());
        List<AlgorithmNavigationItem> items = algorithmNavigationItems(activeDefinition.id());
        if (!items.isEmpty() && currentSubController instanceof AlgorithmSelectionSupport support) {
            support.selectAlgorithm(items.getFirst().id());
        }
    }

    private void setupModuleMenu() {
        moduleNavigation.install();
        syncFamilyNavigatorSelection();
        updateFamilyNavigatorAvailability();
    }

    void rebuildAlgorithmMenu() {
        updateFamilyNavigatorAvailability();
        syncFamilyNavigatorSelection();
    }

    private void selectFamily(WorkbenchModuleDefinition definition) {
        if (definition == null || workspaceMode == WorkspaceMode.PRACTICE) {
            return;
        }
        if (workspaceMode == WorkspaceMode.STRUCTURE) {
            switchToModule(definition);
            return;
        }
        List<AlgorithmNavigationItem> navigationItems = algorithmNavigationItems(definition.id());
        // Navigation remains available for a family whose algorithms declare a different
        // element type. switchToModule selects the registered type before constructing it.
        if (navigationItems.isEmpty()) {
            if (!hasAlgorithmForAnySupportedType(definition.id())) return;
            switchToModule(definition, WorkspaceMode.ALGORITHM, null);
            return;
        }
        String preferred = activeDefinition != null
                && activeDefinition.id().equals(definition.id())
                ? selectedAlgorithmId
                : null;
        String targetAlgorithm = navigationItems.stream()
                .map(AlgorithmNavigationItem::id)
                .filter(id -> java.util.Objects.equals(id, preferred))
                .findFirst()
                .orElse(navigationItems.getFirst().id());
        switchToModule(definition, WorkspaceMode.ALGORITHM, targetAlgorithm);
    }

    void syncFamilyNavigatorSelection() {
        if (moduleNavigation != null) moduleNavigation.syncSelection(activeDefinition == null ? null : activeDefinition.id());
    }

    String familyName(String moduleId) { return moduleNavigation.familyName(moduleId); }
    String familyIndex(String moduleId) { return moduleNavigation.familyIndex(moduleId); }

    private void selectAlgorithm(WorkbenchModuleDefinition definition, String algorithmId) {
        if (activeDefinition == null || !activeDefinition.id().equals(definition.id())) {
            switchToModule(definition, WorkspaceMode.ALGORITHM, algorithmId);
            return;
        }
        List<AlgorithmNavigationItem> available = algorithmNavigationItems(definition.id());
        if (available.stream().noneMatch(item -> item.id().equals(algorithmId))) {
            return;
        }
        setWorkspaceMode(WorkspaceMode.ALGORITHM);
        if (currentSubController instanceof AlgorithmSelectionSupport support) {
            support.selectAlgorithm(algorithmId);
        }
    }

    List<AlgorithmNavigationItem> algorithmNavigationItems(String moduleId) {
        return moduleNavigation == null ? List.of() : moduleNavigation.algorithmNavigationItems(moduleId);
    }

    enum WorkspaceMode {
        STRUCTURE,
        ALGORITHM,
        PRACTICE
    }

    private void setupWorkspaceMode() {
        moduleLifecycle.setupWorkspaceMode();
    }

    @FXML
    private void selectStructureWorkspace() {
        moduleLifecycle.selectStructureWorkspace();
    }

    @FXML
    private void selectAlgorithmWorkspace() {
        moduleLifecycle.selectAlgorithmWorkspace();
    }

    private void setWorkspaceMode(boolean structure) {
        moduleLifecycle.setWorkspaceMode(structure);
    }

    @FXML
    private void selectPracticeWorkspace() {
        moduleLifecycle.selectPracticeWorkspace();
    }

    private void setWorkspaceMode(WorkspaceMode mode) {
        moduleLifecycle.setWorkspaceMode(mode);
    }

    private void setupPracticeWorkspace() {
        WorkbenchPracticeBrowser.install(this, PRACTICE_PROBLEMS.problems());
    }

    private void setupTimelinePresentation() {
        timelinePanel = new TimelineMarkerPanel(timelineMarkers, timelineLabel,
                timelineRuntimeLegendLabel, timelineStructureLegendLabel, timelineObservationLegendLabel,
                () -> currentSubController, this::refreshExecutionPresentation);
        timelinePanel.install();
        setTimelineExpanded(false);
    }

    @FXML
    private void toggleTimelineDetails() {
        boolean expanded = timelineDetailPanel != null && !timelineDetailPanel.isVisible();
        setTimelineExpanded(expanded);
        if (expanded) {
            rebuildTimelineMarkers();
        }
    }

    private void setTimelineExpanded(boolean expanded) {
        if (timelineDetailPanel != null) {
            timelineDetailPanel.setManaged(expanded);
            timelineDetailPanel.setVisible(expanded);
        }
        if (bottomDock != null) {
            bottomDock.getStyleClass().removeAll("timeline-collapsed", "timeline-expanded");
            bottomDock.getStyleClass().add(expanded ? "timeline-expanded" : "timeline-collapsed");
        }
        if (timelineToggleBtn != null) {
            timelineToggleBtn.setText(expanded ? "▲" : "▼");
            timelineToggleBtn.setAccessibleText(I18N.text(expanded
                    ? "action.execution.timeline.collapse"
                    : "action.execution.timeline.expand"));
        }
        if (uiFramework != null) {
            uiFramework.scheduleRefresh();
        }
    }

    @FXML
    private void toggleStructureHistory() {
        setStructureHistoryExpanded(!structureHistoryExpanded);
    }

    private void setStructureHistoryExpanded(boolean expanded) {
        structureHistoryExpanded = expanded;
        if (structureHistoryToggleBtn != null) {
            structureHistoryToggleBtn.setText(expanded ? "▼" : "▲");
        }
        if (uiFramework != null) {
            uiFramework.setStructureHistoryExpanded(expanded);
        } else if (structureHistoryDetails != null) {
            structureHistoryDetails.setManaged(expanded);
            structureHistoryDetails.setVisible(expanded);
        }
    }

    private void setupGlobalEffects() {
        EffectUtils.applyDynamicEffect(
                structureWorkspaceBtn, algorithmWorkspaceBtn, fontSettingsBtn,
                startBtn, pauseBtn, endExecutionBtn, closeExecutionBtn,
                jumpStartBtn, stepBackwardBtn, stepForwardBtn, jumpEndBtn,
                resetBtn, replayBtn, exportBtn, compareBtn, saveSnapshotBtn,
                speed1Btn, speed2Btn, speed4Btn, speed8Btn, speed16Btn);
    }

    private void setupLayoutClips() {
        bindClip(topBar);
        bindClip(workspaceLayer);
        bindClip(structureWorkspacePane);
        bindClip(algorithmWorkspacePane);
        bindClip(bottomDock);
        bindClip(structurePreviewViewport);
        bindClip(visualizationViewport);
    }

    private void bindClip(Region region) {
        if (region == null) {
            return;
        }
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(region.widthProperty());
        clip.heightProperty().bind(region.heightProperty());
        region.setClip(clip);
    }

    private void setupUiFramework() {
        uiFramework = new WorkbenchUiFramework(
                rootPane,
                topBar,
                familyNavigator,
                structureControlRail,
                algorithmControlRail,
                practiceControlRail,
                snapshotPanel,
                diagnosticsPanel,
                structureSelectionOverlay,
                currentStepOverlay,
                algorithmSelectionOverlay,
                structureInspectorTabs,
                algorithmInspectorTabs,
                playbackToolbar,
                structureHistoryDock,
                structureHistoryDetails);
        uiRenderCoordinator = new UiRenderCoordinator(
                FxDispatch.executor(), new UiRenderCoordinator.Participant() {
                    @Override public void applyFont(FontSettings settings) {
                        FONT_SETTINGS_SERVICE.apply(rootPane, settings);
                    }

                    @Override public void prepareStyles(boolean newlyMounted) {
                        if (newlyMounted && appliedFontSettings != null) {
                            FONT_SETTINGS_SERVICE.refreshScriptFonts(rootPane, appliedFontSettings);
                        }
                        if (rootPane.getScene() != null) rootPane.applyCss();
                    }

                    @Override public void refreshWorkbench() {
                        applyWorkbenchLayout();
                    }

                    @Override public CompletionStage<Void> refreshContentGeometry(FontSettings settings) {
                        return publishContentStyle(settings);
                    }
                });
        uiFramework.setRefreshRequester(this::refreshUiFramework);
        uiFramework.setStructureHistoryExpanded(structureHistoryExpanded);
        uiFramework.install();
        refreshUiFramework();
    }

    void refreshUiFramework() {
        if (uiRenderCoordinator != null) uiRenderCoordinator.requestWorkbench();
    }

    private void applyWorkbenchLayout() {
        if (uiFramework == null) return;
        WorkbenchUiFramework.LayoutState state = uiFramework.refresh();
        compactLayout = state.compact();
        narrowLayout = state.narrow();
    }

    void setPageVisibility(VBox page, boolean visible) {
        if (page == null) {
            return;
        }
        page.setManaged(visible);
        page.setVisible(visible);
    }

    private void setControlVisibility(Node control, boolean visible) {
        if (control == null) {
            return;
        }
        control.setManaged(visible);
        control.setVisible(visible);
    }

    private void switchToModule(WorkbenchModuleDefinition definition) {
        moduleLifecycle.switchToModule(definition);
    }

    private void switchToModule(
            WorkbenchModuleDefinition definition,
            WorkspaceMode requestedMode,
            String preferredAlgorithmId) {
        moduleLifecycle.switchToModule(definition, requestedMode, preferredAlgorithmId);
    }

    void updateAlgorithmWorkspaceAvailability(String moduleId) {
        moduleLifecycle.updateAlgorithmWorkspaceAvailability(moduleId);
    }

    void updateFamilyNavigatorAvailability() {
        moduleLifecycle.updateFamilyNavigatorAvailability();
    }

    void updateWorkspaceInteractionState() {
        moduleLifecycle.updateWorkspaceInteractionState();
    }

    void syncAlgorithmSelectionFromController() {
        moduleLifecycle.syncAlgorithmSelectionFromController();
    }

    void handleAlgorithmSelectionChanged(String algorithmId) {
        moduleLifecycle.handleAlgorithmSelectionChanged(algorithmId);
    }

    void configureRuntimeValueType(String moduleId, BaseController<?> controller) {
        typeSelection.configureRuntimeValueType(moduleId, controller);
    }


    boolean isStructurePageVisible() {
        return structureWorkspacePane != null && structureWorkspacePane.isManaged();
    }

    boolean isPracticePageVisible() {
        return practiceWorkspacePane != null && practiceWorkspacePane.isManaged();
    }

    void refreshSnapshotPreviewPresentation() {
        snapshotActions.refreshSnapshotPreviewPresentation();
    }

    void refreshWorkspaceContext() {
        if (activeDefinition == null) {
            return;
        }
        String moduleName = familyName(activeDefinition.id());
        structureWorkspaceSubtitleLabel.setText(moduleName);
        algorithmWorkspaceSubtitleLabel.setText(moduleName);
        algorithmControlsTitleLabel.setText(activeDefinition.id().toUpperCase(Locale.ROOT)
                + " / " + familyIndex(activeDefinition.id()));
        refreshSnapshotCards();
        refreshAlgorithmInputSource();
        refreshStructureSummary();
        refreshExecutionPresentation();
    }

    void refreshSnapshotCards() {
        snapshotActions.refreshCards();
    }

    private StructureSnapshot<?> selectedSavedSnapshot(boolean fallbackToNewest) {
        return snapshotActions.selectedSavedSnapshot(fallbackToNewest);
    }

    private void selectCurrentSnapshotCard() {
        snapshotActions.selectCurrentSnapshotCard();
    }

    private void selectSavedSnapshotCard(StructureSnapshot<?> snapshot) {
        snapshotActions.selectSavedSnapshotCard(snapshot);
    }

    private void applyCurrentStructureAlgorithmInput(boolean logSelection) {
        snapshotActions.applyCurrentStructureAlgorithmInput(logSelection);
    }

    private void applySavedSnapshotAlgorithmInput(StructureSnapshot<?> snapshot, boolean logSelection) {
        snapshotActions.applySavedSnapshotAlgorithmInput(snapshot, logSelection);
    }

    @FXML
    private void useCurrentStructureInput() {
        snapshotActions.useCurrentStructureInput();
    }

    @FXML
    private void useLatestSnapshotInput() {
        snapshotActions.useLatestSnapshotInput();
    }

    void syncSnapshotSelectionFromAlgorithmInput() {
        snapshotActions.syncSnapshotSelectionFromAlgorithmInput();
    }

    void refreshAlgorithmInputSource() {
        snapshotActions.refreshAlgorithmInputSource();
    }

    private StructureSnapshotSupport<?> currentSnapshotSupport() {
        return snapshotActions.currentSnapshotSupport();
    }

    SnapshotAlgorithmInputSupport<?> currentAlgorithmInputSupport() {
        return snapshotActions.currentAlgorithmInputSupport();
    }

    @FXML
    private void saveStructureSnapshot() {
        snapshotActions.saveStructureSnapshot();
    }

    @FXML
    private void restoreSelectedPreviewSnapshot() {
        snapshotActions.restoreSelectedPreviewSnapshot();
    }

    private void restoreSnapshot(StructureSnapshot<?> snapshot) {
        snapshotActions.restoreSnapshot(snapshot);
    }

    private String describeSnapshot(
            StructureSnapshotSupport<?> support,
            StructureSnapshot<?> snapshot) {
        return snapshotActions.describeSnapshot(support, snapshot);
    }

    private String formatSnapshotTime(StructureSnapshot<?> snapshot) {
        return snapshotActions.formatSnapshotTime(snapshot);
    }

    private String shortSnapshotId(StructureSnapshot<?> snapshot) {
        return snapshotActions.shortSnapshotId(snapshot);
    }

    void updateSnapshotActionState() {
        snapshotActions.updateActionState();
    }

    @FXML
    private void toggleLanguage() {
        Locale newLocale = Locale.CHINESE;
        if (I18N.getLocale().getLanguage().equals("zh")) {
            newLocale = Locale.ENGLISH;
        }
        I18N.setLocale(newLocale);
        appendSystemLog(I18N.text(
                "message.system.language_switched", newLocale.getDisplayLanguage(newLocale)));
    }

    void appendSystemLog(String message) {
        if (currentSubController == null) {
            logChannelStore.channel(LogChannelId.system()).appendSystem(message);
            return;
        }
        if (workspaceMode == WorkspaceMode.STRUCTURE) {
            currentSubController.appendStructureSystemMessage(message);
        } else if (workspaceMode == WorkspaceMode.ALGORITHM && selectedAlgorithmId != null) {
            currentSubController.appendAlgorithmSystemMessage(message);
        } else {
            logChannelStore.channel(LogChannelId.system()).appendSystem(message);
        }
    }

    void appendStructureSystemLog(String message) {
        if (currentSubController != null) {
            currentSubController.appendStructureSystemMessage(message);
        } else {
            logChannelStore.channel(LogChannelId.system()).appendSystem(message);
        }
    }

    private String moduleAccentStyleClass(String moduleId) {
        return switch (moduleId) {
            case StructureIds.ARRAY, StructureIds.STACK -> "btn-ran-blue";
            case StructureIds.LINKED_LIST, StructureIds.TREE -> "btn-ran-gold";
            case StructureIds.QUEUE, StructureIds.GRAPH -> "btn-ran-white";
            case StructureIds.MAZE -> "btn-ran-red";
            case StructureIds.STRING -> "btn-ran-gold";
            case StructureIds.HASH -> "btn-ran-red";
            default -> "btn-ran-blue";
        };
    }


    private String workspaceStatusText(String state) {
        return I18N.text("status.workspace." + state.toLowerCase(Locale.ROOT));
    }

    void refreshStructureSummary() {
        if (currentSubController == null) {
            return;
        }
        if (memoryTab.isSelected() || structureMemoryTab.isSelected()) telemetryPresentation.publishMemoryPresentations();
        StructureSnapshot<?> previewSnapshot = null;
        StructureSnapshotSupport<?> snapshotSupport = null;
        if (structureSnapshotPreviewActive && activeDefinition != null) {
            previewSnapshot = selectedSavedSnapshot(false);
            snapshotSupport = currentSnapshotSupport();
            if (previewSnapshot == null || snapshotSupport == null) {
                structureSnapshotPreviewActive = false;
            }
        }
        if (structureSnapshotPreviewActive && previewSnapshot != null && snapshotSupport != null) {
            structureOverview.renderPreview(snapshotSupport, previewSnapshot,
                    describeSnapshot(snapshotSupport, previewSnapshot));
            return;
        }
        RuntimeOverviewModel overview = currentSubController.structureOverview();
        structureOverview.renderLive(overview, currentSubController.structureSummaryText());
    }

    void wireAlgorithmSelection() {
        SnapshotAlgorithmInputSupport<?> inputSupport = currentAlgorithmInputSupport();
        if (inputSupport != null) {
            inputSupport.setAlgorithmInputSourceListener(this::refreshAlgorithmInputSource);
        }
        if (currentSubController instanceof AlgorithmSelectionSupport support) {
            support.setAlgorithmSelectionListener(this::handleAlgorithmSelectionChanged);
        }
    }

    void wireStructureSelection() {
        if (currentSubController instanceof TreeController treeController) {
            treeController.setSelectionListener(selectionInspector::showTreeSelection);
            treeController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof ArrayController arrayController) {
            arrayController.setSelectionListener(selectionInspector::showArraySelection);
            arrayController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof StringController stringController) {
            stringController.setSelectionListener(selectionInspector::showStringSelection);
            stringController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof GraphController graphController) {
            graphController.setSelectionListener(selectionInspector::showGraphSelection);
            graphController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof MazeController mazeController) {
            mazeController.setSelectionListener(selectionInspector::showMazeSelection);
            mazeController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof LinkedListController linkedController) {
            linkedController.setSelectionListener(selectionInspector::showLinkedSelection);
            linkedController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof LinearStructureController linearController) {
            linearController.setSelectionListener(selectionInspector::showLinearSelection);
            linearController.setStructureSelectionEnabled(isStructurePageVisible());
        }
        if (currentSubController instanceof HashTableController hashController) {
            hashController.setSelectionListener(selectionInspector::showHashSelection);
            hashController.setStructureSelectionEnabled(isStructurePageVisible());
        }
    }

    void clearStructureSelection() {
        if (selectionInspector != null) selectionInspector.clear();
    }

    void refreshExecutionPresentation() {
        if (currentSubController == null) {
            if (playbackShell != null) playbackShell.refresh();
            return;
        }
        EventEnvelope current = currentSubController.currentPresentationEvent();
        executionPresentation.render(currentSubController, current);
        // A structural/lifecycle step already refreshes memory in refreshStructureSummary().
        // Avoid publishing the same memory surfaces twice during a single presentation update.
        boolean refreshStructure = current == null || !(current.event() instanceof AlgorithmEvent);
        if (refreshStructure) {
            refreshStructureSummary();
            if (statisticsTab.isSelected()) {
                telemetryPresentation.publishRuntimeOverview(currentSubController.runtimeOverview());
            }
        } else if (statisticsTab.isSelected() || memoryTab.isSelected()) {
            refreshRunSummary();
        }
        if (timelinePanel != null) timelinePanel.refresh();
        if (playbackShell != null) playbackShell.refresh();
    }

    private void updateVisualizationObstruction(boolean currentStepVisible) {
        if (executionPresentation != null) {
            executionPresentation.updateObstruction(currentSubController, currentStepVisible);
        }
    }

    void refreshRunSummary() {
        if (currentSubController == null) return;
        if (memoryTab.isSelected() || structureMemoryTab.isSelected()) telemetryPresentation.publishMemoryPresentations();
        if (statisticsTab.isSelected()) telemetryPresentation.publishRuntimeOverview(currentSubController.runtimeOverview());
    }

    private void rebuildTimelineMarkers() {
        if (timelinePanel != null) timelinePanel.rebuild();
    }

    void refreshPauseText() {
        if (pauseBtn == null) {
            return;
        }
        boolean paused = currentSubController != null && currentSubController.isPaused();
        String key = paused ? "action.execution.resume" : "action.execution.pause";
        pauseBtn.setText(paused ? "▶" : "❚❚");
        pauseBtn.setAccessibleText(I18N.text(key));
    }
}
