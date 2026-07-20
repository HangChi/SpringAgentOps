# Spring Boot Starter 公共 API 契约

- API version：`1.0.0-draft`
- Package root：`io.springagentops.sdk`

## 稳定扩展接口

```java
public interface ContentRedactor {
    RedactionResult redact(ContentCandidate candidate);
}

public interface TraceTransport {
    TransportResult send(ExportRequest request) throws TransportException;
}

public interface TelemetryIdGenerator {
    String newTraceId();
    String newSpanId();
    String newIdempotencyKey();
}
```

约束：

- `ContentRedactor` 不得返回原始可变对象；异常按 fail-closed 处理；
- `TraceTransport` 只在 exporter worker 调用；request 已包含固定 bytes 与 Key；
- `TelemetryIdGenerator` 必须生成满足 001 pattern 的非全零 ID，且并发安全；
- 用户定义同类型 Bean 时默认实现 back off；
- 参数/返回 DTO 为不可变 value types，不包含 Spring AI 类型。

## 非公共 API

Observation handler、queue、batch assembler、retry scheduler、HTTP client、自动配置 Bean 方法与内部 DTO 不承诺兼容。自动配置顶级类名只承诺可供 `exclude` 使用。

## API 兼容验证

- 使用 API signature snapshot 检测删除、改名与方法改义；
- 以自定义 Bean 的 `ApplicationContextRunner` 测试验证 back-off；
- 以 001 Schema 校验 `TraceTransport` 接收的 payload；
- 公共 API 不得引用 `org.springframework.ai.*`。
