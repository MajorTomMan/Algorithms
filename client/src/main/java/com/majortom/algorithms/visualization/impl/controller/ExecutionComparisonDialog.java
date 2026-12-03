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
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.geometry.VPos;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Window;

/** Presents the current execution beside one same-input history entry. */
public final class ExecutionComparisonDialog {
  private static final String UNAVAILABLE = "—";
  private static final double PREFERRED_WIDTH = 780.0;
  private static final double SCREEN_MARGIN = 48.0;
  private static final double HEADER_AND_FOOTER_SPACE = 180.0;
  private static final DateTimeFormatter RUN_TIME = DateTimeFormatter
      .ofPattern("MM-dd HH:mm:ss", Locale.ROOT)
      .withZone(ZoneId.systemDefault());

  private static final List<MetricRow> ALGORITHM_METRICS = List.of(
      new MetricRow("label.workspace.metric.comparisons", ExecutionComparisonDialog::comparisons),
      new MetricRow("label.workspace.metric.swaps", ExecutionComparisonDialog::swaps),
      new MetricRow("label.workspace.metric.events", ExecutionComparisonDialog::events),
      new MetricRow("label.workspace.metric.visual_frames", ExecutionComparisonDialog::frames));

  private static final List<MetricRow> PERFORMANCE_METRICS = List.of(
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
        ? List.of() : entries.subList(1, entries.size());

    Dialog<Void> dialog = new Dialog<>();
    if (owner != null) {
      dialog.initOwner(owner);
    }
    String title = I18N.text("dialog.execution.compare.title");
    dialog.setTitle(title);
    DialogPane pane = dialog.getDialogPane();
    pane.getStyleClass().add("execution-compare-dialog");
    pane.setHeader(dialogHeading(title, !candidates.isEmpty()));
    pane.getButtonTypes().add(ButtonType.CLOSE);
    if (pane.lookupButton(ButtonType.CLOSE) instanceof ButtonBase closeButton) {
      closeButton.setText(I18N.text("action.execution.close"));
      closeButton.getStyleClass().add("execution-compare-close");
    }

    VBox content = new VBox();
    content.getStyleClass().add("execution-compare-content");
    ComboBox<ClientExecutionRecord> selector = candidates.isEmpty() ? null : historySelector(candidates);
    if (selector == null) {
      content.getChildren().add(label(I18N.text("dialog.execution.compare.no_history"),
          "execution-compare-empty"));
    } else {
      content.getChildren().add(historyPicker(selector));
    }
    if (current != null) {
      content.getChildren().add(comparisonSection(current, selector));
    }

    Rectangle2D available = availableScreen(owner);
    ScrollPane scrollPane = new ScrollPane(content);
    scrollPane.getStyleClass().add("execution-compare-scroll");
    scrollPane.setFitToWidth(true);
    scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
    double preferredHeight = current == null ? 110.0 : 500.0;
    scrollPane.setPrefViewportHeight(Math.min(preferredHeight,
        Math.max(1.0, available.getHeight() - HEADER_AND_FOOTER_SPACE)));
    pane.setPrefWidth(Math.min(PREFERRED_WIDTH, Math.max(1.0, available.getWidth() - SCREEN_MARGIN)));
    pane.setContent(scrollPane);
    OperationDialogTheme.apply(dialog, content);
    dialog.show();
  }

  private static VBox dialogHeading(String title, boolean hasHistory) {
    VBox heading = new VBox(label(title, "execution-compare-title"));
    heading.getStyleClass().add("execution-compare-heading");
    if (hasHistory) {
      heading.getChildren().add(label(I18N.text("dialog.execution.compare.header"),
          "execution-compare-subtitle"));
    }
    return heading;
  }

  private static Rectangle2D availableScreen(Window owner) {
    if (owner != null) {
      List<Screen> screens = Screen.getScreensForRectangle(
          owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight());
      if (!screens.isEmpty()) {
        return screens.getFirst().getVisualBounds();
      }
    }
    return Screen.getPrimary().getVisualBounds();
  }

  private static ComboBox<ClientExecutionRecord> historySelector(List<ClientExecutionRecord> candidates) {
    ComboBox<ClientExecutionRecord> selector = new ComboBox<>(
        FXCollections.observableArrayList(candidates));
    selector.setMinWidth(0.0);
    selector.setMaxWidth(Double.MAX_VALUE);
    selector.getStyleClass().add("execution-compare-selector");
    selector.setCellFactory(list -> historyCell());
    selector.setButtonCell(historyCell());
    selector.getSelectionModel().selectLast();
    return WorkbenchTheme.applyControl(selector);
  }

  private static HBox historyPicker(ComboBox<ClientExecutionRecord> selector) {
    Label caption = label(I18N.text("dialog.execution.compare.select_history"), "execution-compare-kicker");
    caption.setLabelFor(selector);
    HBox picker = new HBox(caption, selector);
    picker.getStyleClass().add("execution-compare-picker");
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

  private static GridPane comparisonSection(ClientExecutionRecord current,
      ComboBox<ClientExecutionRecord> selector) {
    boolean hasHistory = selector != null;
    GridPane grid = new GridPane();
    grid.getStyleClass().add("execution-compare-grid");
    grid.setMinWidth(0.0);
    grid.setMaxWidth(Double.MAX_VALUE);
    grid.getColumnConstraints().addAll(column(hasHistory ? 30 : 42), column(hasHistory ? 35 : 58));

    RunCard currentCard = runCard("dialog.execution.compare.current");
    currentCard.root().getStyleClass().add("execution-compare-card-current");
    currentCard.show(current);
    RunCard historyCard = hasHistory ? runCard("dialog.execution.compare.history") : null;
    if (historyCard == null) {
      grid.add(currentCard.root(), 0, 0, 2, 1);
    } else {
      grid.getColumnConstraints().add(column(35));
      grid.add(currentCard.root(), 1, 0);
      grid.add(historyCard.root(), 2, 0);
    }

    List<HistoryValue> historyValues = new ArrayList<>();
    int row = addMetrics(grid, 1, "label.workspace.statistics.algorithm",
        ALGORITHM_METRICS, current, hasHistory, historyValues);
    addMetrics(grid, row, "label.workspace.statistics.performance",
        PERFORMANCE_METRICS, current, hasHistory, historyValues);
    if (selector != null) {
      selector.valueProperty().addListener((observable, before, after) ->
          updateHistory(historyCard, historyValues, after));
      updateHistory(historyCard, historyValues, selector.getValue());
    }
    return grid;
  }

  private static int addMetrics(GridPane grid, int row, String titleKey, List<MetricRow> metrics,
      ClientExecutionRecord current, boolean hasHistory, List<HistoryValue> historyValues) {
    grid.add(label(I18N.text(titleKey), "execution-compare-group"), 0, row++, hasHistory ? 3 : 2, 1);
    for (MetricRow metric : metrics) {
      grid.add(label(I18N.text(metric.labelKey()), "execution-compare-metric-label"), 0, row);
      grid.add(metricValue(metric.value().apply(current)), 1, row);
      if (hasHistory) {
        Label value = metricValue(UNAVAILABLE);
        grid.add(value, 2, row);
        historyValues.add(new HistoryValue(value, metric));
      }
      row++;
    }
    return row;
  }

  private static void updateHistory(RunCard card, List<HistoryValue> values, ClientExecutionRecord history) {
    card.show(history);
    for (HistoryValue value : values) {
      value.label().setText(value.metric().value().apply(history));
    }
  }

  private static ColumnConstraints column(int percent) {
    ColumnConstraints column = new ColumnConstraints();
    column.setMinWidth(0.0);
    column.setPercentWidth(percent);
    return column;
  }

  private static RunCard runCard(String roleKey) {
    Label name = label(UNAVAILABLE, "execution-compare-run-title");
    Label meta = label(UNAVAILABLE, "execution-compare-meta");
    Label status = label(UNAVAILABLE, "execution-compare-status");
    status.setMaxWidth(Region.USE_PREF_SIZE);
    VBox card = new VBox(label(I18N.text(roleKey), "execution-compare-kicker"), name, meta, status);
    card.getStyleClass().add("execution-compare-card");
    card.setMinWidth(0.0);
    GridPane.setValignment(card, VPos.TOP);
    return new RunCard(card, name, meta, status);
  }

  private static Label label(String text, String styleClass) {
    Label label = new Label(text);
    label.getStyleClass().add(styleClass);
    label.setWrapText(true);
    label.setMinWidth(0.0);
    label.setMaxWidth(Double.MAX_VALUE);
    return label;
  }

  private static Label metricValue(String text) {
    Label label = label(text, "execution-compare-metric-value");
    label.setAlignment(Pos.CENTER_RIGHT);
    return label;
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

  private record HistoryValue(Label label, MetricRow metric) {}

  private record RunCard(VBox root, Label algorithmName, Label metadata, Label statusLabel) {
    void show(ClientExecutionRecord record) {
      algorithmName.setText(algorithm(record));
      metadata.setText(record == null ? UNAVAILABLE
          : RUN_TIME.format(record.recording().events().getFirst().timestamp()) + " · " + shortRunId(record));
      statusLabel.setText(status(record));
    }
  }
}
