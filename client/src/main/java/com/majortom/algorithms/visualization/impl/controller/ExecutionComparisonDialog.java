package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.statistics.MetricKeys;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.execution.ClientExecutionRecord;
import com.majortom.algorithms.visualization.international.I18N;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Function;
import javafx.collections.FXCollections;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Presents the current execution beside one same-input history entry. */
public final class ExecutionComparisonDialog {
  private static final String UNAVAILABLE = "—";
  private static final DateTimeFormatter RUN_TIME = DateTimeFormatter
      .ofPattern("MM-dd HH:mm:ss", Locale.ROOT)
      .withZone(ZoneId.systemDefault());

  private static final List<MetricRow> METRICS = List.of(
      new MetricRow("dialog.execution.compare.metric.status", ExecutionComparisonDialog::status),
      new MetricRow("label.common.algorithm", ExecutionComparisonDialog::algorithm),
      new MetricRow("label.workspace.metric.comparisons", ExecutionComparisonDialog::comparisons),
      new MetricRow("label.workspace.metric.swaps", ExecutionComparisonDialog::swaps),
      new MetricRow("label.workspace.metric.events", ExecutionComparisonDialog::events),
      new MetricRow("label.workspace.metric.visual_frames", ExecutionComparisonDialog::frames),
      new MetricRow("label.workspace.metric.event_span", ExecutionComparisonDialog::eventSpan),
      new MetricRow("label.workspace.metric.total_duration", ExecutionComparisonDialog::totalDuration),
      new MetricRow("label.workspace.metric.cpu_time", ExecutionComparisonDialog::cpuTime),
      new MetricRow("label.workspace.metric.peak_memory", ExecutionComparisonDialog::peakMemory));

  private ExecutionComparisonDialog() {}

  /** Opens a comparison view. The first record is the current run. */
  public static void show(Window owner, List<ClientExecutionRecord> records) {
    Objects.requireNonNull(records, "records");
    List<ClientExecutionRecord> entries = List.copyOf(records);
    ClientExecutionRecord current = entries.isEmpty() ? null : entries.getFirst();
    List<ClientExecutionRecord> candidates = entries.size() <= 1
        ? List.of()
        : entries.subList(1, entries.size());

    Dialog<Void> dialog = new Dialog<>();
    if (owner != null) {
      dialog.initOwner(owner);
    }
    dialog.setTitle(I18N.text("dialog.execution.compare.title"));
    dialog.setHeaderText(I18N.text("dialog.execution.compare.header"));
    dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);

    VBox content = new VBox(10);
    ComboBox<ClientExecutionRecord> selector = candidates.isEmpty()
        ? null
        : historySelector(candidates);
    if (!candidates.isEmpty()) {
      content.getChildren().add(historyPicker(selector));
    }
    if (candidates.isEmpty()) {
      Label hint = new Label(I18N.text("dialog.execution.compare.no_history"));
      hint.setWrapText(true);
      content.getChildren().add(hint);
    }
    if (current != null) {
      content.getChildren().add(comparisonSection(current, selector));
    }

    dialog.getDialogPane().setContent(content);
    OperationDialogTheme.apply(dialog);
    dialog.show();
  }

  private static ComboBox<ClientExecutionRecord> historySelector(
      List<ClientExecutionRecord> candidates) {
    ComboBox<ClientExecutionRecord> selector = new ComboBox<>(
        FXCollections.observableArrayList(candidates));
    selector.setMaxWidth(Double.MAX_VALUE);
    selector.getStyleClass().add("dialog-input");
    selector.setCellFactory(list -> historyCell());
    selector.setButtonCell(historyCell());
    selector.getSelectionModel().selectLast();
    return selector;
  }

  private static HBox historyPicker(ComboBox<ClientExecutionRecord> selector) {
    Label label = new Label(I18N.text("dialog.execution.compare.select_history"));
    label.getStyleClass().add("inspector-property-key");

    HBox picker = new HBox(8, label, selector);
    picker.setMaxWidth(Double.MAX_VALUE);
    HBox.setHgrow(selector, Priority.ALWAYS);
    return picker;
  }

  private static ListCell<ClientExecutionRecord> historyCell() {
    return new ListCell<>() {
      @Override
      protected void updateItem(ClientExecutionRecord item, boolean empty) {
        super.updateItem(item, empty);
        setText(empty || item == null ? null : historyItemText(item));
      }
    };
  }

  private static VBox comparisonSection(ClientExecutionRecord current,
      ComboBox<ClientExecutionRecord> selector) {
    VBox section = new VBox(8);
    section.getStyleClass().add("dialog-form-section");

    GridPane grid = new GridPane();
    grid.getStyleClass().add("inspector-property-grid");
    grid.setHgap(14);
    grid.setVgap(8);
    grid.setMaxWidth(Double.MAX_VALUE);
    addColumns(grid);

    Label currentHeader = heading(columnTitle("dialog.execution.compare.current", current));
    Label historyHeader = heading(selector == null
        ? UNAVAILABLE
        : columnTitle("dialog.execution.compare.history", selector.getValue()));
    grid.add(currentHeader, 1, 0);
    grid.add(historyHeader, 2, 0);

    List<Label> historyValues = new ArrayList<>(METRICS.size());
    for (int index = 0; index < METRICS.size(); index++) {
      MetricRow metric = METRICS.get(index);
      int row = index + 1;
      Label key = new Label(I18N.text(metric.labelKey()));
      key.getStyleClass().add("inspector-property-key");
      key.setWrapText(true);
      Label currentValue = value(metric.value().apply(current));
      Label historyValue = value(UNAVAILABLE);
      grid.add(key, 0, row);
      grid.add(currentValue, 1, row);
      grid.add(historyValue, 2, row);
      historyValues.add(historyValue);
    }

    section.getChildren().add(grid);
    if (selector != null) {
      Runnable refresh = () -> {
        ClientExecutionRecord history = selector.getValue();
        historyHeader.setText(history == null
            ? UNAVAILABLE
            : columnTitle("dialog.execution.compare.history", history));
        for (int index = 0; index < METRICS.size(); index++) {
          historyValues.get(index).setText(METRICS.get(index).value().apply(history));
        }
      };
      selector.valueProperty().addListener((observable, oldValue, newValue) -> refresh.run());
      refresh.run();
    }
    return section;
  }

  private static void addColumns(GridPane grid) {
    ColumnConstraints key = new ColumnConstraints();
    key.setMinWidth(138);
    key.setPrefWidth(154);
    ColumnConstraints current = new ColumnConstraints();
    current.setMinWidth(190);
    current.setHgrow(Priority.ALWAYS);
    ColumnConstraints history = new ColumnConstraints();
    history.setMinWidth(190);
    history.setHgrow(Priority.ALWAYS);
    grid.getColumnConstraints().addAll(key, current, history);
  }

  private static Label heading(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("dialog-section-title");
    label.setWrapText(true);
    return label;
  }

  private static Label value(String text) {
    Label label = new Label(text);
    label.setWrapText(true);
    label.setMaxWidth(Double.MAX_VALUE);
    return label;
  }

  private static String columnTitle(String key, ClientExecutionRecord record) {
    return I18N.text(key) + " · " + algorithm(record) + " · " + shortRunId(record);
  }

  private static String historyItemText(ClientExecutionRecord record) {
    return I18N.text("dialog.execution.compare.history.item",
        algorithm(record), RUN_TIME.format(record.recording().events().getFirst().timestamp()),
        shortRunId(record));
  }

  private static String shortRunId(ClientExecutionRecord record) {
    String runId = record.recording().runId();
    return runId.length() <= 8 ? runId : runId.substring(0, 8);
  }

  private static String algorithm(ClientExecutionRecord record) {
    if (record == null) {
      return UNAVAILABLE;
    }
    try {
      return AlgorithmCatalog.name(record.operationId());
    } catch (IllegalArgumentException exception) {
      return record.operationId();
    }
  }

  private static String status(ClientExecutionRecord record) {
    return record == null
        ? UNAVAILABLE
        : I18N.text("status.workspace." + record.result().status().name().toLowerCase(Locale.ROOT));
  }

  private static String comparisons(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE : Long.toString(
        record.recording().statistics().metric(MetricKeys.COMPARISONS));
  }

  private static String swaps(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE : Long.toString(
        record.recording().statistics().metric(MetricKeys.SWAPS));
  }

  private static String events(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE : Long.toString(
        record.recording().statistics().totalEventCount());
  }

  private static String frames(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE : Long.toString(record.visualFrameCount());
  }

  private static String eventSpan(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE
        : duration(record.recording().summary().timing().eventSpan());
  }

  private static String totalDuration(ClientExecutionRecord record) {
    if (record == null) {
      return UNAVAILABLE;
    }
    return record.recording().summary().timing().totalDuration()
        .map(ExecutionComparisonDialog::duration)
        .orElse(UNAVAILABLE);
  }

  private static String cpuTime(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE
        : nanos(record.recording().summary().resources().cpuTimeNanos());
  }

  private static String peakMemory(ClientExecutionRecord record) {
    return record == null ? UNAVAILABLE
        : bytes(record.recording().summary().resources().peakMemoryBytes());
  }

  private static String duration(Duration value) {
    return value.toMillis() + "ms";
  }

  private static String nanos(OptionalLong value) {
    return value.isPresent() ? duration(Duration.ofNanos(value.orElseThrow())) : UNAVAILABLE;
  }

  private static String bytes(OptionalLong value) {
    if (value.isEmpty()) {
      return UNAVAILABLE;
    }
    long bytes = value.orElseThrow();
    if (bytes < 1024L) {
      return bytes + "B";
    }
    double kilobytes = bytes / 1024.0d;
    if (kilobytes < 1024.0d) {
      return String.format(Locale.ROOT, "%.1fKB", kilobytes);
    }
    return String.format(Locale.ROOT, "%.1fMB", kilobytes / 1024.0d);
  }

  private record MetricRow(String labelKey, Function<ClientExecutionRecord, String> value) {}
}
