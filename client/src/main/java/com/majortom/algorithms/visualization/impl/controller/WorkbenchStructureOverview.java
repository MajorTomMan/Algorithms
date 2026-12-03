package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.metrics.MetricItem;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewModel;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewText;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import java.util.List;
import javafx.scene.control.Label;

/** Renders the live structure summary or a read-only snapshot preview. */
final class WorkbenchStructureOverview {
    private final WorkbenchViewBindings view;

    WorkbenchStructureOverview(WorkbenchViewBindings view) {
        this.view = view;
    }

    @SuppressWarnings("unchecked") // The workbench pairs the snapshot with its owning module.
    void renderPreview(StructureSnapshotSupport<?> support,
            StructureSnapshot<?> snapshot, String description) {
        StructureSnapshotSupport<Object> snapshotSupport = (StructureSnapshotSupport<Object>) support;
        String primary = snapshotSupport.snapshotPrimaryCount(snapshot.state());
        String secondary = snapshotSupport.snapshotSecondaryCount(snapshot.state());
        setText(view.structureOverviewLabel, description);
        setText(view.structureNodeCountLabel, primary);
        setText(view.structureHeightLabel, secondary);
        setText(view.overviewPrimaryValue, primary);
        setText(view.overviewSecondaryValue, secondary);
        setText(view.overviewEventsValue, "—");
        setState(I18N.text("status.workspace.preview"));
    }

    void renderLive(RuntimeOverviewModel overview, String summary) {
        String ready = I18N.text("status.workspace.ready");
        setText(view.structureOverviewLabel, summary == null || summary.isBlank() ? ready : summary);
        List<MetricItem> metrics = overview.structureMetrics();
        renderMetric(metrics, 0, view.structurePrimaryMetricTitleLabel, view.structureNodeCountLabel,
                view.overviewPrimaryTitleLabel, view.overviewPrimaryValue);
        renderMetric(metrics, 1, view.structureSecondaryMetricTitleLabel, view.structureHeightLabel,
                view.overviewSecondaryTitleLabel, view.overviewSecondaryValue);
        renderMetric(metrics, 2, null, null, view.overviewEventsTitleLabel, view.overviewEventsValue);
        setState(ready);
    }

    private void setState(String state) {
        setText(view.structureStateLabel, state);
        setText(view.overviewStateValue, state);
    }

    private static void renderMetric(List<MetricItem> metrics, int index,
            Label compactTitle, Label compactValue, Label overviewTitle, Label overviewValue) {
        if (index >= metrics.size()) {
            setText(compactValue, "—");
            setText(overviewValue, "—");
            return;
        }
        MetricItem metric = metrics.get(index);
        String title = RuntimeOverviewText.label(metric);
        String value = RuntimeOverviewText.value(metric);
        setText(compactTitle, title);
        setText(overviewTitle, title);
        setText(compactValue, value);
        setText(overviewValue, value);
    }

    private static void setText(Label label, String value) {
        if (label != null) {
            label.setText(value);
        }
    }
}
