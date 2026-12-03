package com.majortom.algorithms.visualization;

import com.majortom.algorithms.core.runtime.ExecutionResult;
import com.majortom.algorithms.core.runtime.ExecutionStatus;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import com.majortom.algorithms.visualization.execution.ClientExecutionRecord;
import com.majortom.algorithms.visualization.international.I18N;

import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/** Caches the localized result text while preserving module-specific output presentation hooks. */
final class ControllerResultPresentation {
    @FunctionalInterface
    interface OutputPresenter {
        AlgorithmResultPresentation present(String algorithmId, AlgorithmInput input, Object output);
    }

    private final Supplier<ClientExecutionRecord> currentRecord;
    private final OutputPresenter outputPresenter;
    private AlgorithmResultPresentation cached;
    private Locale cachedLocale;

    ControllerResultPresentation(Supplier<ClientExecutionRecord> currentRecord,
            OutputPresenter outputPresenter) {
        this.currentRecord = Objects.requireNonNull(currentRecord, "currentRecord");
        this.outputPresenter = Objects.requireNonNull(outputPresenter, "outputPresenter");
    }

    AlgorithmResultPresentation latest() {
        ClientExecutionRecord record = currentRecord.get();
        if (record == null) {
            return new AlgorithmResultPresentation(I18N.text("label.workspace.result.none"));
        }
        Locale locale = I18N.getLocale();
        if (cached == null || !locale.equals(cachedLocale)) {
            cached = present(record);
            cachedLocale = locale;
        }
        return cached;
    }

    void clear() {
        cached = null;
        cachedLocale = null;
    }

    private AlgorithmResultPresentation present(ClientExecutionRecord record) {
        ExecutionResult result = record.result();
        if (result.failure().isPresent()) {
            var failure = result.failure().get();
            return new AlgorithmResultPresentation(failure.code() + "\n" + failure.message());
        }
        if (result.status() == ExecutionStatus.COMPLETED) {
            return outputPresenter.present(record.operationId(), record.input(),
                    result.output().orElse(null));
        }
        return new AlgorithmResultPresentation(result.status().name());
    }
}
