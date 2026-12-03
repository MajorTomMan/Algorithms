package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.domain.execution.RunCompletedEvent;
import com.majortom.algorithms.core.event.algorithm.AlgorithmEvent;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.visualization.BaseController;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import java.util.Locale;
import javafx.geometry.Insets;
import javafx.scene.control.Label;

/** Renders the result and step overlay and gives the visualizer their viewport insets. */
final class WorkbenchExecutionPresentation {
    private static final double OVERLAY_PADDING = 24.0d;

    private final WorkbenchViewBindings view;

    WorkbenchExecutionPresentation(WorkbenchViewBindings view) {
        this.view = view;
    }

    void render(BaseController<?> controller, EventEnvelope current) {
        AlgorithmResultPresentation result = controller.latestResultPresentation();
        boolean showStep = current != null && !(current.event() instanceof AlgorithmEvent);
        if (view.currentStepOverlay != null) {
            view.currentStepOverlay.setManaged(showStep);
            view.currentStepOverlay.setVisible(showStep);
        }
        updateObstruction(controller, showStep);
        if (showStep) {
            renderStep(current, result);
        }
        if (view.timelineCursorLabel != null) {
            if (current == null) {
                view.timelineCursorLabel.setText("");
            }
            view.timelineCursorLabel.setVisible(false);
        }
        setText(view.resultLabel, result.text());
        setText(view.resultPreviewLabel, result.text());
    }

    void updateObstruction(BaseController<?> controller, boolean showStep) {
        if (controller == null || controller.getVisualizer() == null) {
            return;
        }
        double left = showStep && view.currentStepOverlay != null
                ? view.currentStepOverlay.getWidth() + OVERLAY_PADDING : 0.0d;
        double right = view.algorithmSelectionOverlay != null && view.algorithmSelectionOverlay.isVisible()
                ? view.algorithmSelectionOverlay.getWidth() + OVERLAY_PADDING : 0.0d;
        controller.getVisualizer().setViewportObstructionInsets(new Insets(0.0d, right, 0.0d, left));
    }

    private void renderStep(EventEnvelope step, AlgorithmResultPresentation result) {
        String kind = WorkbenchEventText.eventDisplayName(step);
        String detail = WorkbenchEventText.describeCurrentStep(step);
        if (step.event() instanceof RunCompletedEvent) {
            if (result.title() != null) {
                kind = result.title();
            }
            if (result.detail() != null) {
                detail = result.detail();
            }
        }
        setText(view.currentStepSequenceLabel, String.format(Locale.ROOT, "#%04d", step.sequence()));
        setText(view.currentStepKindLabel, kind);
        setText(view.currentStepDetailLabel, detail);
    }

    private static void setText(Label label, String text) {
        if (label != null) {
            label.setText(text);
        }
    }
}
