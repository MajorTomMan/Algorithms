package com.majortom.algorithms.visualization.execution;

import com.majortom.algorithms.visualization.structure.AlgorithmInputSource;
import java.util.Objects;

/** The frozen data and optional parameters used to prepare an algorithm run. */
public record AlgorithmInput(AlgorithmInputSource source, Object data, Object parameters) {
  public AlgorithmInput {
    Objects.requireNonNull(source, "source");
    Objects.requireNonNull(data, "data");
  }
}
