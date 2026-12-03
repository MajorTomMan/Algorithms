package com.majortom.algorithms.visualization;

import javafx.scene.control.Button;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Binds the shared Workbench buttons and keeps their enabled state coherent. */
final class ControllerWorkbenchActions {
    private final BooleanSupplier running;
    private final BooleanSupplier paused;
    private final BooleanSupplier playbackAvailable;
    private final BooleanSupplier executionRecordAvailable;
    private final BooleanSupplier liveStepAvailable;
    private final BooleanSupplier replayActive;
    private final Runnable start;
    private final Runnable pause;
    private final Runnable reset;
    private final Runnable replay;
    private final Runnable stepBackward;
    private final Runnable stepForward;
    private final Runnable export;
    private final Runnable compare;

    private Button startButton;
    private Button pauseButton;
    private Button resetButton;
    private Button replayButton;
    private Button stepBackwardButton;
    private Button stepForwardButton;
    private Button exportButton;
    private Button compareButton;

    ControllerWorkbenchActions(
            BooleanSupplier running,
            BooleanSupplier paused,
            BooleanSupplier playbackAvailable,
            BooleanSupplier executionRecordAvailable,
            BooleanSupplier liveStepAvailable,
            BooleanSupplier replayActive,
            Runnable start,
            Runnable pause,
            Runnable reset,
            Runnable replay,
            Runnable stepBackward,
            Runnable stepForward,
            Runnable export,
            Runnable compare) {
        this.running = Objects.requireNonNull(running, "running");
        this.paused = Objects.requireNonNull(paused, "paused");
        this.playbackAvailable = Objects.requireNonNull(playbackAvailable, "playbackAvailable");
        this.executionRecordAvailable = Objects.requireNonNull(executionRecordAvailable,
                "executionRecordAvailable");
        this.liveStepAvailable = Objects.requireNonNull(liveStepAvailable, "liveStepAvailable");
        this.replayActive = Objects.requireNonNull(replayActive, "replayActive");
        this.start = Objects.requireNonNull(start, "start");
        this.pause = Objects.requireNonNull(pause, "pause");
        this.reset = Objects.requireNonNull(reset, "reset");
        this.replay = Objects.requireNonNull(replay, "replay");
        this.stepBackward = Objects.requireNonNull(stepBackward, "stepBackward");
        this.stepForward = Objects.requireNonNull(stepForward, "stepForward");
        this.export = Objects.requireNonNull(export, "export");
        this.compare = Objects.requireNonNull(compare, "compare");
    }

    void bind(Button startButton, Button pauseButton, Button resetButton, Button replayButton,
            Button stepBackwardButton, Button stepForwardButton, Button exportButton,
            Button compareButton) {
        clear();
        this.startButton = startButton;
        this.pauseButton = pauseButton;
        this.resetButton = resetButton;
        this.replayButton = replayButton;
        this.stepBackwardButton = stepBackwardButton;
        this.stepForwardButton = stepForwardButton;
        this.exportButton = exportButton;
        this.compareButton = compareButton;
        if (startButton != null) startButton.setOnAction(event -> start.run());
        if (pauseButton != null) pauseButton.setOnAction(event -> pause.run());
        if (resetButton != null) resetButton.setOnAction(event -> reset.run());
        if (replayButton != null) replayButton.setOnAction(event -> replay.run());
        if (stepBackwardButton != null) {
            stepBackwardButton.setOnAction(event -> {
                if (!running.getAsBoolean()) stepBackward.run();
            });
        }
        if (stepForwardButton != null) {
            stepForwardButton.setOnAction(event -> {
                if (!running.getAsBoolean() || paused.getAsBoolean()) stepForward.run();
            });
        }
        if (exportButton != null) exportButton.setOnAction(event -> export.run());
        if (compareButton != null) compareButton.setOnAction(event -> compare.run());
    }

    void update() {
        boolean unavailable = running.getAsBoolean() || !playbackAvailable.getAsBoolean();
        if (pauseButton != null) pauseButton.setDisable(!running.getAsBoolean() && !replayActive.getAsBoolean());
        if (replayButton != null) replayButton.setDisable(unavailable);
        if (stepBackwardButton != null) stepBackwardButton.setDisable(unavailable);
        if (stepForwardButton != null) {
            boolean replayStepAvailable = !running.getAsBoolean() && playbackAvailable.getAsBoolean();
            stepForwardButton.setDisable(!liveStepAvailable.getAsBoolean() && !replayStepAvailable);
        }
        boolean recordUnavailable = running.getAsBoolean() || !executionRecordAvailable.getAsBoolean();
        if (exportButton != null) exportButton.setDisable(recordUnavailable);
        if (compareButton != null) compareButton.setDisable(recordUnavailable);
    }

    void clear() {
        if (startButton != null) startButton.setOnAction(null);
        if (pauseButton != null) pauseButton.setOnAction(null);
        if (resetButton != null) resetButton.setOnAction(null);
        if (replayButton != null) replayButton.setOnAction(null);
        if (stepBackwardButton != null) stepBackwardButton.setOnAction(null);
        if (stepForwardButton != null) stepForwardButton.setOnAction(null);
        if (exportButton != null) exportButton.setOnAction(null);
        if (compareButton != null) compareButton.setOnAction(null);
    }
}
