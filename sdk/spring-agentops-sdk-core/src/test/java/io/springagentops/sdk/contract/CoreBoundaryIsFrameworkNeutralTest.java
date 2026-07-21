package io.springagentops.sdk.contract;

import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import io.springagentops.sdk.ContentCandidate;
import io.springagentops.sdk.ContentRedactor;
import io.springagentops.sdk.RedactionResult;
import io.springagentops.sdk.TelemetryIdGenerator;
import io.springagentops.sdk.internal.BoundedTelemetryQueue;
import io.springagentops.sdk.internal.CaptureContent;
import io.springagentops.sdk.internal.CompletedSpanRecord;
import io.springagentops.sdk.internal.CompletedSpanSink;
import io.springagentops.sdk.internal.DefaultContentRedactor;
import io.springagentops.sdk.internal.QueueConfigurationException;
import io.springagentops.sdk.internal.QueueFullPolicy;
import io.springagentops.sdk.internal.QueueOfferResult;
import io.springagentops.sdk.internal.QueueState;
import io.springagentops.sdk.internal.RedactionRules;
import io.springagentops.sdk.internal.ResourceIdentity;
import io.springagentops.sdk.internal.TraceBatchJsonSerializer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class CoreBoundaryIsFrameworkNeutralTest {

    private static final List<Class<?>> CORE_BOUNDARY_TYPES = List.of(
            ContentCandidate.class,
            ContentRedactor.class,
            RedactionResult.class,
            TelemetryIdGenerator.class,
            BoundedTelemetryQueue.class,
            CaptureContent.class,
            CompletedSpanRecord.class,
            CompletedSpanSink.class,
            DefaultContentRedactor.class,
            QueueConfigurationException.class,
            QueueFullPolicy.class,
            QueueOfferResult.class,
            QueueState.class,
            RedactionRules.class,
            ResourceIdentity.class,
            TraceBatchJsonSerializer.class);

    @Test
    void publicCoreBoundaryDoesNotExposeSpringAiTypes() {
        var exposedTypeNames = CORE_BOUNDARY_TYPES.stream()
                .flatMap(CoreBoundaryIsFrameworkNeutralTest::publicApiTypes)
                .map(Type::getTypeName)
                .toList();

        assertThat(exposedTypeNames)
                .noneMatch(typeName -> typeName.contains("org.springframework.ai"));
    }

    private static Stream<Type> publicApiTypes(Class<?> boundaryType) {
        Stream<Type> constructorTypes = Arrays.stream(boundaryType.getConstructors())
                .flatMap(constructor -> Arrays.stream(constructor.getGenericParameterTypes()));
        Stream<Type> methodTypes = Arrays.stream(boundaryType.getMethods())
                .flatMap(method -> Stream.concat(
                        Stream.of(method.getGenericReturnType()),
                        Arrays.stream(method.getGenericParameterTypes())));
        Stream<Type> recordComponentTypes = boundaryType.isRecord()
                ? Arrays.stream(boundaryType.getRecordComponents())
                        .map(component -> component.getGenericType())
                : Stream.empty();
        return Stream.of(constructorTypes, methodTypes, recordComponentTypes)
                .flatMap(stream -> stream);
    }
}
