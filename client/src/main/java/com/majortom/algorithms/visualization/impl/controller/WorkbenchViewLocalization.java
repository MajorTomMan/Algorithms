package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.visualization.international.I18N;
import javafx.scene.control.Label;

/** Connects the workbench controls to their localized text bindings. */
final class WorkbenchViewLocalization {
    private WorkbenchViewLocalization() {}

    static void bind(WorkbenchViewBindings view) {
        view.structureWorkspaceBtn.textProperty().bind(I18N.createStringBinding("label.workspace.structure"));
        view.algorithmWorkspaceBtn.textProperty().bind(I18N.createStringBinding("label.workspace.algorithm"));
        view.practiceWorkspaceBtn.textProperty().bind(I18N.createStringBinding("label.workspace.practice"));
        view.structureWorkspaceTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.structure"));
        view.algorithmWorkspaceTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.algorithm"));
        view.practiceWorkspaceTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.practice"));
        view.practiceCatalogTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.practice.catalog"));
        view.practiceCatalogHintLabel.textProperty().bind(I18N.createStringBinding("label.workspace.practice.hint"));
        view.practiceEmptyLabel.textProperty().bind(I18N.createStringBinding("label.workspace.practice.empty"));
        view.structureLiveLabel.setText(I18N.text("label.workspace.structure.live"));
        view.algorithmInputTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.algorithm.input_source"));
        view.structurePreviewTitleLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.structure.preview"));
        view.structurePreviewHintLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.structure.preview.hint"));
        view.snapshotTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.snapshots"));
        view.snapshotQuickTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.snapshot.quick"));
        view.structureStateMetricTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.metric.state"));
        view.selectedValueCaptionLabel.textProperty().bind(I18N.createStringBinding("label.workspace.selection.value"));
        view.algorithmSelectedValueCaptionLabel.textProperty().bind(I18N.createStringBinding("label.workspace.selection.value"));
        view.structureInspectorTab.textProperty().bind(I18N.createStringBinding("label.workspace.inspector"));
        view.structureSnapshotsTab.textProperty().bind(I18N.createStringBinding("label.workspace.snapshots"));
        view.structureLogTab.textProperty().bind(I18N.createStringBinding("label.panel.structure_log.tab"));
        view.structureMemoryTab.textProperty().bind(I18N.createStringBinding("label.workspace.memory"));
        view.inspectorSnapshotsHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.snapshots"));
        view.structureSnapshotPreviewBadgeLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.snapshot.preview_read_only"));
        view.snapshotPreviewNoticeTitleLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.snapshot.preview_read_only"));
        view.snapshotPreviewNoticeHintLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.snapshot.preview_hint"));
        view.snapshotPreviewRestoreBtn.textProperty().bind(
                I18N.createStringBinding("action.workspace.restore_snapshot"));
        view.overviewStateTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.metric.state"));
        view.structureHistoryTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.structure.history"));
        view.saveSnapshotBtn.textProperty().bind(I18N.createStringBinding("action.workspace.save_snapshot"));
        view.currentSelectionHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.selection.current"));
        view.structureOverviewHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.structure.overview"));
        view.algorithmViewTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.algorithm.current_step"));
        view.viewportHintLabel.textProperty().bind(
                I18N.createStringBinding("label.workspace.algorithm.preview.hint"));
        view.statsTitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.run_summary"));
        view.statsSubtitleLabel.textProperty().bind(I18N.createStringBinding("label.workspace.statistics.subtitle"));
        view.structureMetricsHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.statistics.structure"));
        view.algorithmMetricsHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.statistics.algorithm"));
        view.performanceMetricsHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.statistics.performance"));
        view.statisticsTab.textProperty().bind(I18N.createStringBinding("label.workspace.statistics"));
        view.eventTab.textProperty().bind(I18N.createStringBinding("label.workspace.event"));
        view.logTab.textProperty().bind(I18N.createStringBinding("label.panel.algorithm_log.tab"));
        view.memoryTab.textProperty().bind(I18N.createStringBinding("label.workspace.memory"));
        view.resultTab.textProperty().bind(I18N.createStringBinding("label.workspace.result"));
        view.currentEventHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.event.current"));
        view.eventRunSummaryHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.run_summary"));
        view.resultPreviewHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.result.preview"));
        view.resultHeadingLabel.textProperty().bind(I18N.createStringBinding("label.workspace.result"));
        view.logTitleLabel.textProperty().bind(I18N.createStringBinding("label.panel.algorithm_log"));
        view.structureLogTitleLabel.textProperty().bind(I18N.createStringBinding("label.panel.structure_log"));
        view.liveLabel.textProperty().bind(I18N.createStringBinding("label.panel.live"));
        view.startBtn.textProperty().bind(I18N.createStringBinding("action.execution.run_algorithm"));
        view.resetBtn.setText("✕");
        view.replayBtn.textProperty().bind(I18N.createStringBinding("action.execution.replay"));
        view.exportBtn.textProperty().bind(I18N.createStringBinding("action.execution.export"));
        view.compareBtn.textProperty().bind(I18N.createStringBinding("action.execution.compare"));
        view.delayLabel.textProperty().bind(I18N.createStringBinding("label.execution.delay"));
        view.timelineLabel.textProperty().bind(I18N.createStringBinding("label.execution.timeline.full"));
        view.speedLabel.textProperty().bind(I18N.createStringBinding("label.execution.speed"));
        view.timelineRuntimeLegendLabel.textProperty().bind(I18N.createStringBinding("label.execution.legend.runtime"));
        view.timelineStructureLegendLabel.textProperty().bind(I18N.createStringBinding("label.execution.legend.structure"));
        view.timelineObservationLegendLabel.textProperty().bind(I18N.createStringBinding("label.execution.legend.observation"));
        Label logPlaceholder = new Label();
        logPlaceholder.textProperty().bind(I18N.createStringBinding("label.panel.algorithm_log.prompt"));
        view.logView.setPlaceholder(logPlaceholder);
        Label structureLogPlaceholder = new Label();
        structureLogPlaceholder.textProperty().bind(I18N.createStringBinding("label.panel.structure_log.prompt"));
        view.structureLogView.setPlaceholder(structureLogPlaceholder);
        view.stepBackwardBtn.setText("‹");
        view.stepBackwardBtn.accessibleTextProperty().bind(
                I18N.createStringBinding("action.execution.step.backward"));
        view.stepForwardBtn.setText("›");
        view.stepForwardBtn.accessibleTextProperty().bind(
                I18N.createStringBinding("action.execution.step.forward"));
        view.jumpStartBtn.accessibleTextProperty().bind(
                I18N.createStringBinding("action.execution.jump.start"));
        view.jumpEndBtn.accessibleTextProperty().bind(
                I18N.createStringBinding("action.execution.jump.end"));
        view.endExecutionBtn.textProperty().bind(I18N.createStringBinding("action.execution.end"));
        view.closeExecutionBtn.textProperty().bind(I18N.createStringBinding("action.execution.close"));
    }
}
