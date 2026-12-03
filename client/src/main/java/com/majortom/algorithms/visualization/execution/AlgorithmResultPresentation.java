package com.majortom.algorithms.visualization.execution;

import java.util.Objects;

/** Result tab text and optional detail for the completed step overlay. */
public record AlgorithmResultPresentation(String text, String title, String detail) {
  public AlgorithmResultPresentation {
    Objects.requireNonNull(text, "text");
  }

  public AlgorithmResultPresentation(String text) {
    this(text, null, null);
  }
}
