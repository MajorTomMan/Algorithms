package com.majortom.algorithms.algorithm.graph.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.majortom.algorithms.algorithm.graph.model.City;
import com.majortom.algorithms.algorithm.graph.model.Region;
import com.majortom.algorithms.algorithm.graph.model.Road;
import com.majortom.algorithms.algorithm.io.AlgorithmResourceLoader;
import com.majortom.algorithms.core.annotation.Algorithm;
import com.majortom.algorithms.core.annotation.AlgorithmEntry;
import com.majortom.algorithms.core.annotation.AlgorithmInitialize;
import com.majortom.algorithms.core.domain.observation.GraphObservationDomains;
import com.majortom.algorithms.core.event.algorithm.AlgorithmEvent;
import com.majortom.algorithms.core.runtime.AlgorithmEvents;
import com.majortom.algorithms.core.metadata.GraphDirection;
import com.majortom.algorithms.structure.graph.Edge;
import com.majortom.algorithms.structure.graph.Graph;
import com.majortom.algorithms.structure.graph.GraphStructure;
import com.majortom.algorithms.structure.graph.Vertex;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;

/** 城市路网的 Dijkstra 最短路径，回放按实际边 ID 标记路线。 */
@Algorithm(id = ShortestPath.ID, name = "最短路径", types = {City.class}, structure = GraphStructure.class)
public final class ShortestPath {
  public static final String ID = "shortest-path";
  private static final String DEFAULT_DATASET = "demo";
  private String fromId = "sz";
  private String toId = "gz";

  @AlgorithmInitialize
  public void init(GraphStructure<City> graph) {
    RoadDataset dataset = loadDataset(setting("ALGORITHMS_ROAD_DATASET", DEFAULT_DATASET));
    fromId = setting("ALGORITHMS_ROAD_FROM", dataset.fromId());
    toId = setting("ALGORITHMS_ROAD_TO", dataset.toId());
    graph.initialize(dataset.createGraph(graph.direction()).snapshot());
  }

  /** Loads a preset explicitly without altering any caller graph. */
  public static RoadDataset loadDataset(String dataset) {
    if (dataset == null || !dataset.matches("[a-z0-9-]+")) {
      throw new IllegalArgumentException("invalid road dataset name: " + dataset);
    }
    Dataset config = AlgorithmResourceLoader.load("graph/regions/" + dataset + "/region.json",
        new TypeReference<Dataset>() {});
    List<City> cities = AlgorithmResourceLoader.load(config.cities(), new TypeReference<List<City>>() {});
    List<Road> roads = AlgorithmResourceLoader.load(config.roads(), new TypeReference<List<Road>>() {});
    return new RoadDataset(new Region(config.name(), cities, roads), config.fromId(), config.toId());
  }

  @AlgorithmEntry
  public Optional<Route> execute(GraphStructure<City> graph) {
    return find(graph, fromId, toId);
  }

  /** 不读取示例资源；在调用者提供的图中按业务 ID 查询。 */
  public Optional<Route> find(GraphStructure<City> graph, String from, String to) {
    Objects.requireNonNull(graph, "graph");
    Vertex<City> source = requireVertex(graph, from);
    Vertex<City> target = requireVertex(graph, to);
    for (Edge<City> edge : graph.edges()) {
      double weight = graph.weight(edge);
      if (!Double.isFinite(weight) || weight < 0.0) {
        throw new IllegalArgumentException("Dijkstra requires finite non-negative weights");
      }
    }

    Map<Long, Double> distances = new HashMap<>();
    Map<Long, Previous> predecessors = new HashMap<>();
    PriorityQueue<Pending> queue = new PriorityQueue<>(
        Comparator.comparingDouble(Pending::distance)
            .thenComparingLong(item -> item.vertex().id()));
    distances.put(source.id(), 0.0);
    queue.add(new Pending(source, 0.0));
    while (!queue.isEmpty()) {
      Pending item = queue.remove();
      Vertex<City> current = item.vertex();
      if (item.distance() > distances.get(current.id())) {
        continue;
      }
      AlgorithmEvents.visited(GraphObservationDomains.VERTEX, current.id());
      if (current.id() == target.id()) {
        Route result = trace(source, target, item.distance(), predecessors);
        publish(result);
        return Optional.of(result);
      }
      for (Edge<City> edge : graph.outgoingEdges(current)) {
        Vertex<City> next = edge.to();
        if (edge.to().id() == current.id()) {
          next = edge.from();
        }
        AlgorithmEvents.examined(GraphObservationDomains.VERTEX, current.id(), next.id());
        double weight = graph.weight(edge);
        double candidate = item.distance() + weight;
        if (candidate < distances.getOrDefault(next.id(), Double.POSITIVE_INFINITY)) {
          distances.put(next.id(), candidate);
          predecessors.put(next.id(), new Previous(current, edge, weight));
          queue.add(new Pending(next, candidate));
        }
      }
    }
    AlgorithmEvents.computed("最短路径", new AlgorithmEvent.ValueRef(from + " → " + to),
        new AlgorithmEvent.ValueRef("不可达"));
    return Optional.empty();
  }

  private static Route trace(Vertex<City> source, Vertex<City> target, double distance,
      Map<Long, Previous> predecessors) {
    List<String> cityIds = new ArrayList<>();
    List<Leg> legs = new ArrayList<>();
    Vertex<City> current = target;
    cityIds.add(current.value().id());
    while (current.id() != source.id()) {
      Previous previous = predecessors.get(current.id());
      Edge<City> edge = previous.edge();
      String roadId = null;
      if (edge.value() instanceof Road road) {
        roadId = road.id();
      }
      legs.add(new Leg(edge.id(), roadId, previous.vertex().value().id(), current.value().id(),
          previous.weight()));
      current = previous.vertex();
      cityIds.add(current.value().id());
    }
    Collections.reverse(cityIds);
    Collections.reverse(legs);
    return new Route(source.value().id(), target.value().id(), distance, cityIds, legs);
  }

  private static void publish(Route route) {
    List<AlgorithmEvent.Reference> edges = new ArrayList<>();
    for (Leg leg : route.legs()) {
      edges.add(new AlgorithmEvent.EntityRef(GraphObservationDomains.EDGE, leg.edgeId()));
    }
    if (!edges.isEmpty()) {
      AlgorithmEvents.pathFound(edges);
    }
    AlgorithmEvents.computed("最短路径", new AlgorithmEvent.ValueRef(route.fromId() + " → " + route.toId()),
        new AlgorithmEvent.ValueRef("总距离 " + route.distance() + "，" + route.legs().size() + " 段"));
  }

  private static Vertex<City> requireVertex(GraphStructure<City> graph, String id) {
    if (id == null || id.isBlank()) {
      throw new IllegalArgumentException("route endpoint ID is required");
    }
    Vertex<City> found = null;
    for (Vertex<City> vertex : graph.vertices()) {
      if (id.equals(vertex.value().id())) {
        if (found != null) {
          throw new IllegalArgumentException("duplicate route endpoint: " + id);
        }
        found = vertex;
      }
    }
    if (found == null) {
      throw new IllegalArgumentException("unknown route endpoint: " + id);
    }
    return found;
  }

  private static String setting(String name, String fallback) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) {
      return fallback;
    }
    return value.strip();
  }

  private record Pending(Vertex<City> vertex, double distance) {}
  private record Previous(Vertex<City> vertex, Edge<City> edge, double weight) {}
  public record Dataset(String name, String cities, String roads, String fromId, String toId) {}
  public record RoadDataset(Region region, String fromId, String toId) {
    public Graph<City> createGraph(GraphDirection direction) {
      return Graph.from(direction, City.class, region);
    }
  }
  public record Leg(long edgeId, String roadId, String fromId, String toId, double distance) {}
  public record Route(String fromId, String toId, double distance, List<String> cityIds, List<Leg> legs) {
    public Route {
      cityIds = List.copyOf(cityIds);
      legs = List.copyOf(legs);
    }
  }
}
