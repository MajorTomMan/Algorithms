package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.algorithm.graph.impl.ShortestPath;
import com.majortom.algorithms.algorithm.graph.model.City;
import com.majortom.algorithms.core.metadata.GraphDirection;
import com.majortom.algorithms.core.registry.AlgorithmDescriptor;
import com.majortom.algorithms.core.snapshot.GraphSnapshot;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.structure.graph.Graph;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import com.majortom.algorithms.visualization.execution.AlgorithmRunRequest;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.runtime.graph.GraphEventReducer;
import com.majortom.algorithms.visualization.runtime.graph.GraphViewState;
import com.majortom.algorithms.visualization.structure.AlgorithmInputSource;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Owns shortest-path route source, direction, and endpoint controls. */
final class GraphRouteControls {
    static final String WORKBENCH_INPUT = "workbench";
    private static final List<String> ROAD_SOURCES = List.of(
            WORKBENCH_INPUT, "province", "city", "district", "mixed", "demo");

    interface Host {
        ComboBox<String> routeSourceSelector();

        ComboBox<String> routeDirectionSelector();

        ComboBox<City> routeFromSelector();

        ComboBox<City> routeToSelector();

        VBox routeOptions();

        Label routeInputHint();

        StructureSnapshot<GraphSnapshot<Object>> algorithmInputSnapshot();

        GraphSnapshot<Object> selectedAlgorithmSnapshot();

        String selectedAlgorithmId();

        ReadOnlyBooleanProperty runningProperty();

        void invalidateExecutionForInputChange();

        void showAlgorithmState();

        void setVisibleManaged(Node node, boolean visible);

        void localizeChoiceCells(ComboBox<String> selector, Function<String, String> displayName);

    }

    private final Host host;
    private Runnable roadInputListener = () -> { };
    private ShortestPath.RoadDataset roadDataset;
    private GraphSnapshot<City> roadPresetSnapshot;
    private int roadPresetDirection;
    private boolean updatingRouteControls;

    GraphRouteControls(Host host) {
        this.host = host;
    }

    void bind() {
        ComboBox<String> source = host.routeSourceSelector();
        ComboBox<String> direction = host.routeDirectionSelector();
        ComboBox<City> from = host.routeFromSelector();
        ComboBox<City> to = host.routeToSelector();
        source.getItems().setAll(ROAD_SOURCES);
        host.localizeChoiceCells(source, id -> I18N.text("label.graph.route.source." + id));
        direction.getItems().setAll(
                "label.graph.structure.directed", "label.graph.structure.undirected");
        host.localizeChoiceCells(direction, I18N::text);
        String initial = System.getenv("ALGORITHMS_ROAD_DATASET");
        if (initial == null || !ROAD_SOURCES.contains(initial)) initial = WORKBENCH_INPUT;
        source.setValue(initial);
        direction.getSelectionModel().select(0);
        bindRouteCitySelector(from);
        bindRouteCitySelector(to);
        host.routeOptions().disableProperty().bind(host.runningProperty());
        source.valueProperty().addListener((value, before, after) -> {
            roadDataset = null;
            roadPresetSnapshot = null;
            if (!updatingRouteControls) routeSettingsChanged(true);
        });
        direction.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls && usesRoadPreset()) {
                roadPresetDirection = direction.getSelectionModel().getSelectedIndex();
                roadPresetSnapshot = null;
                routeSettingsChanged(false);
            }
        });
        from.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls) routeSettingsChanged(false);
        });
        to.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls) routeSettingsChanged(false);
        });
        if (!WORKBENCH_INPUT.equals(initial)) {
            from.getProperties().put("defaultId", Objects.toString(System.getenv("ALGORITHMS_ROAD_FROM"), ""));
            to.getProperties().put("defaultId", Objects.toString(System.getenv("ALGORITHMS_ROAD_TO"), ""));
        }
    }

    void setAlgorithmInputSourceListener(Runnable listener) {
        roadInputListener = listener == null ? () -> { } : listener;
    }

    void notifyInputSourceChanged() {
        roadInputListener.run();
    }

    boolean usesRoadPreset() {
        ComboBox<String> source = host.routeSourceSelector();
        return ShortestPath.ID.equals(host.selectedAlgorithmId())
                && source != null && source.getValue() != null
                && !WORKBENCH_INPUT.equals(source.getValue());
    }

    AlgorithmInputSource algorithmInputSource() {
        if (usesRoadPreset()) return AlgorithmInputSource.PRESET;
        return host.algorithmInputSnapshot() == null
                ? AlgorithmInputSource.CURRENT : AlgorithmInputSource.SAVED;
    }

    GraphSnapshot<City> routePresetSnapshot() {
        return roadPresetSnapshot;
    }

    void useWorkbenchRoadSource() {
        ComboBox<String> source = host.routeSourceSelector();
        if (source != null && !WORKBENCH_INPUT.equals(source.getValue())) {
            updatingRouteControls = true;
            try {
                source.setValue(WORKBENCH_INPUT);
            } finally {
                updatingRouteControls = false;
            }
        }
    }

    AlgorithmRunRequest<GraphViewState> prepareShortestPathRun() {
        refresh(false);
        City from = host.routeFromSelector().getValue();
        City to = host.routeToSelector().getValue();
        GraphSnapshot<City> snapshot = routeInputSnapshot();
        if (snapshot == null || from == null || to == null) return null;
        AlgorithmDescriptor descriptor = AlgorithmCatalog.graphDescriptor(City.class, ShortestPath.ID);
        ShortestPath.RouteOptions options = new ShortestPath.RouteOptions(from.id(), to.id());
        return new AlgorithmRunRequest<>(descriptor,
                new AlgorithmInput(algorithmInputSource(), snapshot, options),
                () -> Graph.fromSnapshot(snapshot),
                () -> new GraphEventReducer(snapshot));
    }

    AlgorithmResultPresentation presentAlgorithmOutput(AlgorithmInput input, Object output) {
        if (!(output instanceof ShortestPath.RouteResult result)) return null;
        GraphSnapshot<?> snapshot = input.data() instanceof GraphSnapshot<?> graphSnapshot
                ? graphSnapshot : null;
        Map<String, String> names = routeCityNames(snapshot);
        String title = I18N.text("label.graph.route.completed");
        ShortestPath.Route route = result.route();
        if (route == null) {
            String detail = I18N.text("message.graph.route.unreachable",
                    names.getOrDefault(result.fromId(), result.fromId()),
                    names.getOrDefault(result.toId(), result.toId()));
            return new AlgorithmResultPresentation(detail, title, detail);
        }
        List<String> stops = route.cityIds().stream()
                .map(id -> names.getOrDefault(id, id)).toList();
        String summary = I18N.text("message.graph.route.result", String.join(" → ", stops),
                formatRouteDistance(route.distance()), route.legs().size());
        if (route.legs().isEmpty()) return new AlgorithmResultPresentation(summary, title, summary);
        List<String> legs = new ArrayList<>();
        for (ShortestPath.Leg leg : route.legs()) {
            String id = leg.roadId() == null ? "#" + leg.edgeId() : leg.roadId();
            legs.add(id + " (" + formatRouteDistance(leg.distance()) + ")");
        }
        String detail = summary + "\n"
                + I18N.text("message.graph.route.legs", String.join(" → ", legs));
        return new AlgorithmResultPresentation(detail, title, summary);
    }

    void refresh(boolean resetEndpoints) {
        VBox options = host.routeOptions();
        if (options == null) return;
        boolean shortestPath = ShortestPath.ID.equals(host.selectedAlgorithmId());
        host.setVisibleManaged(options, shortestPath);
        if (!shortestPath) return;
        boolean preset = usesRoadPreset();
        updatingRouteControls = true;
        try {
            ComboBox<String> direction = host.routeDirectionSelector();
            direction.setDisable(!preset);
            GraphSnapshot<City> input;
            try {
                if (preset) {
                    direction.getSelectionModel().select(roadPresetDirection);
                    if (roadDataset == null) roadDataset = ShortestPath.loadDataset(
                            host.routeSourceSelector().getValue());
                    if (roadPresetSnapshot == null) {
                        GraphDirection graphDirection = direction.getSelectionModel().getSelectedIndex() == 1
                                ? GraphDirection.UNDIRECTED : GraphDirection.DIRECTED;
                        roadPresetSnapshot = roadDataset.createGraph(graphDirection).snapshot();
                    }
                } else {
                    int index = host.selectedAlgorithmSnapshot().direction().isDirected() ? 0 : 1;
                    direction.getSelectionModel().select(index);
                }
                input = routeInputSnapshot();
            } catch (RuntimeException error) {
                host.routeInputHint().setText(I18N.text(
                        "message.graph.route.load_failed", error.getMessage()));
                clearSelector(host.routeFromSelector());
                clearSelector(host.routeToSelector());
                return;
            }
            List<City> cities = input.vertices().stream().map(GraphSnapshot.Vertex::value).toList();
            String from = preset ? roadDataset.fromId() : null;
            String to = preset ? roadDataset.toId() : null;
            updateRouteCitySelector(host.routeFromSelector(), cities, from, 0, resetEndpoints);
            updateRouteCitySelector(host.routeToSelector(), cities, to,
                    Math.min(1, cities.size() - 1), resetEndpoints);
            String hint = cities.isEmpty() ? "message.graph.route.empty"
                    : preset ? "message.graph.route.preset"
                    : host.algorithmInputSnapshot() != null
                    ? "message.graph.route.snapshot" : "message.graph.route.current";
            host.routeInputHint().setText(I18N.text(hint));
        } finally {
            updatingRouteControls = false;
        }
    }

    private GraphSnapshot<City> routeInputSnapshot() {
        if (usesRoadPreset()) return roadPresetSnapshot;
        GraphSnapshot<Object> input = host.selectedAlgorithmSnapshot();
        List<GraphSnapshot.Vertex<City>> vertices = new ArrayList<>();
        for (GraphSnapshot.Vertex<Object> vertex : input.vertices()) {
            vertices.add(new GraphSnapshot.Vertex<>(vertex.id(), City.class.cast(vertex.value())));
        }
        return new GraphSnapshot<>(input.direction(), vertices, input.edges());
    }

    private void routeSettingsChanged(boolean resetEndpoints) {
        host.invalidateExecutionForInputChange();
        refresh(resetEndpoints);
        host.showAlgorithmState();
        roadInputListener.run();
    }

    private void bindRouteCitySelector(ComboBox<City> selector) {
        selector.setConverter(new StringConverter<>() {
            @Override public String toString(City city) {
                return city == null ? "" : city.name() + " · " + city.id();
            }

            @Override public City fromString(String text) {
                return null;
            }
        });
    }

    private void updateRouteCitySelector(ComboBox<City> selector, List<City> cities,
            String defaultId, int fallbackIndex, boolean reset) {
        City before = selector.getValue();
        if (!cities.equals(selector.getItems())) selector.getItems().setAll(cities);
        if (!reset && before != null && cities.contains(before)) {
            selector.setValue(before);
            return;
        }
        String launchId = (String) selector.getProperties().remove("defaultId");
        if (launchId != null && !launchId.isBlank() && usesRoadPreset()) defaultId = launchId;
        for (City city : cities) {
            if (city.id().equals(defaultId)) {
                selector.setValue(city);
                return;
            }
        }
        if (cities.isEmpty()) {
            selector.getSelectionModel().clearSelection();
            selector.setValue(null);
        } else {
            selector.getSelectionModel().select(fallbackIndex);
        }
    }

    private static void clearSelector(ComboBox<City> selector) {
        selector.getItems().clear();
        selector.setValue(null);
    }

    private static Map<String, String> routeCityNames(GraphSnapshot<?> snapshot) {
        Map<String, String> names = new HashMap<>();
        if (snapshot == null) return names;
        for (GraphSnapshot.Vertex<?> vertex : snapshot.vertices()) {
            if (vertex.value() instanceof City city) names.put(city.id(), city.name());
        }
        return names;
    }

    private static String formatRouteDistance(double distance) {
        return BigDecimal.valueOf(distance).stripTrailingZeros().toPlainString();
    }
}
