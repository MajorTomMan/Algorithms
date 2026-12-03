package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.practice.runtime.model.ProblemDescriptor;
import com.majortom.algorithms.visualization.logging.LogView;
import com.majortom.algorithms.visualization.memory.MemoryProfileView;
import com.majortom.algorithms.visualization.layout.PlaybackToolbar;
import com.majortom.algorithms.visualization.layout.WorkbenchHeader;
import com.majortom.algorithms.visualization.navigation.FamilyNavigator;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Controls injected from MainControls.fxml before the workbench is initialized. */
abstract class WorkbenchViewBindings {
    @FXML
    BorderPane rootPane;
    @FXML
    WorkbenchHeader topBar;
    @FXML
    Button structureWorkspaceBtn;
    @FXML
    Button algorithmWorkspaceBtn;
    @FXML
    Button practiceWorkspaceBtn;
    @FXML
    VBox valueTypeBox;
    @FXML
    Label algorithmValueTypeLabel;
    @FXML
    VBox algorithmValueTypeBox;
    @FXML
    ComboBox<ValueTypeOption> algorithmValueTypeSelector;
    @FXML
    VBox structureKindHost;
    @FXML
    Label valueTypeLabel;
    @FXML
    ComboBox<ValueTypeOption> valueTypeSelector;
    @FXML
    Label hashValueTypeLabel;
    @FXML
    ComboBox<ValueTypeOption> hashValueTypeSelector;
    @FXML
    Button fontSettingsBtn;
    @FXML
    StackPane workspaceLayer;
    @FXML
    VBox structureWorkspacePane;
    @FXML
    VBox algorithmWorkspacePane;
    @FXML
    VBox practiceWorkspacePane;
    @FXML
    Label practiceWorkspaceTitleLabel;
    @FXML
    Label practiceCatalogTitleLabel;
    @FXML
    Label practiceCatalogHintLabel;
    @FXML
    ListView<ProblemDescriptor> practiceProblemList;
    @FXML
    Label practiceProblemNameLabel;
    @FXML
    Label practiceProblemMetaLabel;
    @FXML
    Label practiceProblemEntryLabel;
    @FXML
    Label practiceEmptyLabel;
    @FXML
    HBox structureWorkspaceBody;
    @FXML
    HBox algorithmWorkspaceBody;
    @FXML
    FamilyNavigator familyNavigator;
    @FXML
    VBox structureControlsHost;
    @FXML
    VBox algorithmControlsHost;
    @FXML
    HBox customControlBox;
    @FXML
    VBox structureControlRail;
    @FXML
    VBox algorithmControlRail;
    @FXML
    VBox practiceControlRail;
    @FXML
    VBox snapshotPanel;
    @FXML
    HBox structureSnapshotPreviewBadge;
    @FXML
    Label structureSnapshotPreviewBadgeLabel;
    @FXML
    Label structureSnapshotPreviewIdLabel;
    @FXML
    VBox snapshotPreviewNotice;
    @FXML
    Label snapshotPreviewNoticeTitleLabel;
    @FXML
    Label snapshotPreviewNoticeIdLabel;
    @FXML
    Label snapshotPreviewNoticeHintLabel;
    @FXML
    Button snapshotPreviewRestoreBtn;
    @FXML
    VBox snapshotCards;
    @FXML
    Label structureHistoryTitleLabel;
    @FXML
    Label structureHistoryCountLabel;
    @FXML
    HBox structureHistoryCards;
    @FXML
    VBox structureHistoryDock;
    @FXML
    ScrollPane structureHistoryDetails;
    @FXML
    Button structureHistoryToggleBtn;
    @FXML
    VBox structureSelectionOverlay;
    @FXML
    Label selectedEntityTitleLabel;
    @FXML
    Label selectedEntityHintLabel;
    @FXML
    Label selectedNodeIdLabel;
    @FXML
    Label selectedNodeValueLabel;
    @FXML
    Label selectedValueCaptionLabel;
    @FXML
    VBox structureInspectorBody;
    @FXML
    Label currentSelectionHeadingLabel;
    @FXML
    Label structureOverviewHeadingLabel;
    @FXML
    Label structureOverviewLabel;
    @FXML
    Label overviewPrimaryTitleLabel;
    @FXML
    Label overviewPrimaryValue;
    @FXML
    Label overviewSecondaryTitleLabel;
    @FXML
    Label overviewSecondaryValue;
    @FXML
    Label overviewEventsTitleLabel;
    @FXML
    Label overviewEventsValue;
    @FXML
    Label overviewStateTitleLabel;
    @FXML
    Label overviewStateValue;
    @FXML
    Label inspectorSnapshotsHeadingLabel;
    @FXML
    Tab structureInspectorTab;
    @FXML
    Tab structureSnapshotsTab;
    @FXML
    Tab structureLogTab;
    @FXML
    Tab structureMemoryTab;
    @FXML
    MemoryProfileView structureMemoryView;
    @FXML
    VBox inspectorSnapshotCards;
    @FXML
    Label structurePrimaryMetricTitleLabel;
    @FXML
    Label structureNodeCountLabel;
    @FXML
    Label structureSecondaryMetricTitleLabel;
    @FXML
    Label structureHeightLabel;
    @FXML
    Label structureStateMetricTitleLabel;
    @FXML
    Label structureStateLabel;
    @FXML
    StackPane structurePreviewViewport;
    @FXML
    VBox structurePreviewEmpty;
    @FXML
    StackPane visualizationViewport;
    @FXML
    StackPane visualizationContainer;
    @FXML
    VBox diagnosticsPanel;
    @FXML
    VBox bottomDock;
    @FXML
    PlaybackToolbar playbackToolbar;
    @FXML
    HBox timelineRow;
    @FXML
    Label menuTitleLabel;
    @FXML
    Label currentStepSequenceLabel;
    @FXML
    Label currentStepKindLabel;
    @FXML
    Label currentStepDetailLabel;
    @FXML
    VBox currentStepOverlay;
    @FXML
    VBox algorithmSelectionOverlay;
    @FXML
    Label algorithmSelectedEntityTitleLabel;
    @FXML
    Label algorithmSelectedEntityHintLabel;
    @FXML
    Label algorithmSelectedNodeIdLabel;
    @FXML
    Label algorithmSelectedNodeValueLabel;
    @FXML
    Label algorithmSelectedValueCaptionLabel;
    @FXML
    Label eventKindLabel;
    @FXML
    Region eventKindDot;
    @FXML
    Label eventDetailsLabel;
    @FXML
    Label resultLabel;
    @FXML
    Label resultPreviewLabel;
    @FXML
    Label runMetric1Title;
    @FXML
    Label runMetric1Value;
    @FXML
    Label runMetric2Title;
    @FXML
    Label runMetric2Value;
    @FXML
    Label runMetric3Title;
    @FXML
    Label runMetric3Value;
    @FXML
    Label runMetric4Title;
    @FXML
    Label runMetric4Value;
    @FXML
    Label timelineCursorLabel;
    @FXML
    TabPane structureInspectorTabs;
    @FXML
    TabPane algorithmInspectorTabs;
    @FXML
    Tab statisticsTab;
    @FXML
    Tab eventTab;
    @FXML
    Tab logTab;
    @FXML
    Tab memoryTab;
    @FXML
    MemoryProfileView algorithmMemoryView;
    @FXML
    Tab resultTab;
    @FXML
    Label currentEventHeadingLabel;
    @FXML
    Label eventRunSummaryHeadingLabel;
    @FXML
    Label resultPreviewHeadingLabel;
    @FXML
    Label resultHeadingLabel;
    @FXML
    Pane timelineMarkers;
    @FXML
    FlowPane timelineDetails;
    @FXML
    VBox timelineDetailPanel;
    @FXML
    Region timelineStatusDot;
    @FXML
    Label timelineStatusLabel;
    @FXML
    Button timelineToggleBtn;
    @FXML
    Button speed1Btn;
    @FXML
    Button speed2Btn;
    @FXML
    Button speed4Btn;
    @FXML
    Button speed8Btn;
    @FXML
    Button speed16Btn;
    @FXML
    Label structureWorkspaceTitleLabel;
    @FXML
    Label structureWorkspaceSubtitleLabel;
    @FXML
    Label structureControlsTitleLabel;
    @FXML
    Label structureLiveLabel;
    @FXML
    Label algorithmWorkspaceTitleLabel;
    @FXML
    Label algorithmWorkspaceSubtitleLabel;
    @FXML
    Label algorithmInputTitleLabel;
    @FXML
    Button currentInputBtn;
    @FXML
    Button savedInputBtn;
    @FXML
    Label algorithmControlsTitleLabel;
    @FXML
    Label structurePreviewTitleLabel;
    @FXML
    Label structurePreviewHintLabel;
    @FXML
    Label snapshotTitleLabel;
    @FXML
    Label snapshotQuickTitleLabel;
    @FXML
    Label snapshotCountLabel;
    @FXML
    Button saveSnapshotBtn;
    @FXML
    Label algorithmViewTitleLabel;
    @FXML
    Label viewportHintLabel;
    @FXML
    Label statsTitleLabel;
    @FXML
    Label statsSubtitleLabel;
    @FXML
    Label structureMetricsHeadingLabel;
    @FXML
    Label algorithmMetricsHeadingLabel;
    @FXML
    Label performanceMetricsHeadingLabel;
    @FXML
    VBox algorithmMetricsSection;
    @FXML
    GridPane structureMetricsGrid;
    @FXML
    GridPane algorithmMetricsGrid;
    @FXML
    GridPane performanceMetricsGrid;
    @FXML
    Label liveLabel;
    @FXML
    Label logTitleLabel;
    @FXML
    Label structureLogTitleLabel;
    @FXML
    Label statsLabel;
    @FXML
    Label delayLabel;
    @FXML
    Label timelineLabel;
    @FXML
    Label speedLabel;
    @FXML
    Label timelineRuntimeLegendLabel;
    @FXML
    Label timelineStructureLegendLabel;
    @FXML
    Label timelineObservationLegendLabel;
    @FXML
    LogView logView;
    @FXML
    LogView structureLogView;
    @FXML
    Button startBtn;
    @FXML
    Button pauseBtn;
    @FXML
    Button jumpStartBtn;
    @FXML
    Button endExecutionBtn;
    @FXML
    Button closeExecutionBtn;
    @FXML
    Button jumpEndBtn;
    @FXML
    Button resetBtn;
    @FXML
    Button replayBtn;
    @FXML
    Button stepBackwardBtn;
    @FXML
    Button stepForwardBtn;
    @FXML
    Button exportBtn;
    @FXML
    Button compareBtn;
    @FXML
    Slider delaySlider;
    @FXML
    Slider timelineSlider;
}
