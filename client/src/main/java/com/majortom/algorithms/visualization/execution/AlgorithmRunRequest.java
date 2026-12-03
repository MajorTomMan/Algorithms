package com.majortom.algorithms.visualization.execution;

import com.majortom.algorithms.core.registry.AlgorithmDescriptor;
import com.majortom.algorithms.core.runtime.ExecutionOperation;
import com.majortom.algorithms.visualization.runtime.EventReducer;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Everything the workbench needs to start a registered algorithm. The working
 * structure is restored before recording starts; the reducer factory supplies
 * the same initial view for live execution and replay.
 */
public record AlgorithmRunRequest<S>(AlgorithmDescriptor descriptor, AlgorithmInput input,
    Supplier<?> workingStructure, Supplier<? extends EventReducer<S>> reducerFactory,
    Function<Object, ?> resultFromStructure) {
  public AlgorithmRunRequest {
    Objects.requireNonNull(descriptor, "descriptor");
    Objects.requireNonNull(input, "input");
    Objects.requireNonNull(workingStructure, "workingStructure");
    Objects.requireNonNull(reducerFactory, "reducerFactory");
  }

  public AlgorithmRunRequest(AlgorithmDescriptor descriptor, AlgorithmInput input,
      Supplier<?> workingStructure, Supplier<? extends EventReducer<S>> reducerFactory) {
    this(descriptor, input, workingStructure, reducerFactory, null);
  }

  public ExecutionOperation<?> prepareOperation() {
    Object structure = workingStructure.get();
    return () -> {
      Object result = descriptor.invoke(structure, input.parameters());
      if (result == null && resultFromStructure != null) {
        return resultFromStructure.apply(structure);
      }
      return result;
    };
  }
}
