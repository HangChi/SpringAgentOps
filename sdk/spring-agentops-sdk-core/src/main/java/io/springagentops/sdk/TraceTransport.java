package io.springagentops.sdk;

@FunctionalInterface
public interface TraceTransport {

    TransportResult send(ExportRequest request) throws TransportException;
}
