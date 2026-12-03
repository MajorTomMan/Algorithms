package com.majortom.algorithms.visualization;

import com.majortom.algorithms.visualization.render.runtime.StructureRenderDriver;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.SimpleLongProperty;

import java.util.Objects;
import java.util.function.Consumer;

/** Keeps the editable structure state separate from the current replay frame. */
final class ControllerStructureState<S> {
    private final BaseVisualizer<S> visualizer;
    private final StructureRenderDriver<S> renderDriver;
    private final Consumer<S> onPresentationStateChanged;
    private final LongProperty revision = new SimpleLongProperty();
    private S latestViewState;
    private S latestStructureState;

    ControllerStructureState(
            BaseVisualizer<S> visualizer,
            StructureRenderDriver<S> renderDriver,
            Consumer<S> onPresentationStateChanged) {
        this.visualizer = visualizer;
        this.renderDriver = renderDriver;
        this.onPresentationStateChanged = Objects.requireNonNull(
                onPresentationStateChanged, "onPresentationStateChanged");
    }

    void renderViewState(S state) {
        renderViewState(state, false);
    }

    void renderViewState(S state, boolean coalescible) {
        if (state == null) {
            return;
        }
        latestViewState = state;
        if (visualizer != null) {
            renderDriver.render(state, coalescible);
        }
        onPresentationStateChanged.accept(state);
    }

    void renderPreviewState(S state) {
        if (state != null && visualizer != null) {
            renderDriver.render(state);
        }
    }

    void renderStructureState(S state) {
        storeStructureState(state);
        if (state != null && visualizer != null) {
            renderDriver.render(state);
        }
    }

    void storeStructureState(S state) {
        if (state == null) {
            return;
        }
        latestStructureState = state;
        revision.set(revision.get() + 1L);
    }

    void restoreAlgorithmState() {
        if (latestViewState != null && visualizer != null) {
            renderDriver.render(latestViewState);
        }
    }

    void restoreStructureState() {
        if (latestStructureState != null && visualizer != null) {
            renderDriver.render(latestStructureState);
            return;
        }
        if (latestViewState != null && visualizer != null) {
            renderDriver.render(latestViewState);
        }
    }

    void clearAlgorithmState() {
        latestViewState = null;
    }

    S latestViewState() {
        return latestViewState;
    }

    S latestStructureState() {
        return latestStructureState;
    }

    ReadOnlyLongProperty revisionProperty() {
        return revision;
    }

    Object structureMemoryRoot() {
        return latestStructureState != null ? latestStructureState : latestViewState;
    }
}
