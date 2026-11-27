package lt.tsx.headlessmc.conformance;

import lt.tsx.headlessmc.api.Session;

public record ConformanceCheck(String name, Body body) {
    @FunctionalInterface
    public interface Body {
        void run(Session session, Stage stage) throws Exception;
    }
}
